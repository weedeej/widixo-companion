package com.cutline.companion;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebChromeClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLException;

public final class MainActivity extends Activity {
    private static final int PICK_DOCUMENT = 1;
    private static final int INSTALL_PERMISSION = 2;
    private static final int PICK_SKILL = 3;
    private final ExecutorService pairing = Executors.newSingleThreadExecutor();
    private final ProjectNotifications notifications = new ProjectNotifications(this);
    private final ExecutorService events = Executors.newSingleThreadExecutor();
    private final ExecutorService commands = Executors.newFixedThreadPool(4);
    private final ExecutorService transfers = Executors.newSingleThreadExecutor();
    private static final String LIGHT_THEME = "lightTheme";
    private boolean lightTheme;
    private FrameLayout frame;
    private WebView browser;
    private Desktop desktop;
    private Documents pending;
    private ValueCallback<Uri[]> skillPicker;
    private Peer skillPeer;
    private WebBundles web;
    private NativeUpdate offer;
    private NativeUpdate hostFallback;
    private boolean checkingRelease;
    private int offeredVersion = BuildConfig.VERSION_CODE;
    private NativeUpdate waitingForPermission;
    private final Runnable watchdog = () -> pairing.execute(this::restoreEditor);

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        lightTheme = getPreferences(MODE_PRIVATE).getBoolean(LIGHT_THEME, false);
        if (lightTheme) setTheme(R.style.AppThemeLight);
        super.onCreate(state);
        desktop = new Desktop(this);
        frame = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            frame.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets box = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(box.left, box.top, box.right, box.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        browser = new WebView(this);
        WebSettings settings = browser.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptCookie(false);
        web = new WebBundles(getNoBackupFilesDir().toPath().resolve("editor"), getAssets()::open);
        browser.setWebViewClient(new LocalWeb(web, desktop));
        browser.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                                       FileChooserParams params) {
                if (view != browser || !LocalWeb.HOME.equals(view.getUrl()) || pending != null
                        || skillPicker != null || params.getMode() != FileChooserParams.MODE_OPEN) return false;
                boolean markdown = false;
                for (String type : params.getAcceptTypes()) {
                    if (".md".equals(type) || "text/markdown".equals(type)) markdown = true;
                }
                if (!markdown) return false;
                skillPicker = callback;
                try {
                    skillPeer = desktop.requireConnected();
                    // Many Android document providers report .md as text/plain or
                    // application/octet-stream. The editor checks the selected file.
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_SKILL);
                } catch (Exception unavailable) {
                    finishSkill(null);
                    notice("Couldn’t open the Markdown picker.");
                }
                return true;
            }

            @Override public Bitmap getDefaultVideoPoster() {
                // Avoid the WebView play glyph obscuring the editor during a seek.
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        });
        browser.addJavascriptInterface(new Bridge(), "CutlineAndroid");

        frame.addView(browser, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        setContentView(frame);
        applyAppearance(lightTheme);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
        browser.loadUrl(LocalWeb.HOME);
        checkRelease(null);
    }

    // API 26–32 fallback. API 33+ uses the predictive back dispatcher above.
    @SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        browser.evaluateJavascript("typeof window.cutlineBack === 'function' && window.cutlineBack() !== false",
                handled -> { if (!"true".equals(handled)) moveTaskToBack(true); });
    }

    // The signed editor owns the preference. Mirror it for the native insets
    // and the next cold start, without reloading the connected WebView.
    @SuppressWarnings("deprecation")
    private void applyAppearance(boolean light) {
        if (isDestroyed() || isFinishing()) return;
        if (light != lightTheme) {
            lightTheme = light;
            getPreferences(MODE_PRIVATE).edit().putBoolean(LIGHT_THEME, light).apply();
        }
        int color = getColor(light ? R.color.background_light : R.color.background);
        frame.setBackgroundColor(color);
        browser.setBackgroundColor(color);
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(color);
            getWindow().setNavigationBarColor(color);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (controller != null) controller.setSystemBarsAppearance(light ? mask : 0, mask);
        } else {
            View decor = getWindow().getDecorView();
            int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            int flags = decor.getSystemUiVisibility();
            decor.setSystemUiVisibility(light ? flags | mask : flags & ~mask);
        }
    }

    private final class Bridge {
        @JavascriptInterface public void setLightTheme(boolean light) {
            runOnUiThread(() -> applyAppearance(light));
        }
        @JavascriptInterface public void request(String id, String action, String json) {
            try {
                JSONObject args = new JSONObject(json);
                switch (action) {
                    case "connect", "resume", "status", "disconnect" -> submit(pairing, id, () -> {
                        Object result = desktop.pairing(action, args);
                        if (result instanceof JSONObject response && response.optBoolean("temporary"))
                            notice("Secure storage is unavailable. This connection lasts for this session.");
                        return result;
                    });
                    case "syncUi" -> submit(pairing, id, MainActivity.this::syncUi);
                    case "webReady" -> submit(pairing, id, () -> {
                        runOnUiThread(() -> browser.removeCallbacks(watchdog));
                        try {
                            web.confirm();
                        } catch (Exception e) {
                            restoreEditor();
                        }
                        return true;
                    });
                    case "call" -> submit(commands, id, () -> desktop.command(args));
                    case "events" -> submit(events, id, () -> {
                        long since = args.getLong("since");
                        JSONObject batch = (JSONObject) desktop.events(since);
                        notifications.receive(batch, since);
                        return batch;
                    });
                    case "upload", "save" -> {
                        Documents files = new Documents(id, desktop.requireConnected(), action, args);
                        runOnUiThread(() -> pick(files));
                    }
                    default -> reply(id, false, "Unknown companion action.");
                }
            } catch (Exception e) {
                reject(id, e);
            }
        }
    }

    private void notice(String message) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing())
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    // On a new connection, check for signed updates before loading the editor.
    // During the trial reload the verified candidate must start without another download.
    private boolean syncUi() throws Exception {
        Peer peer = desktop.requireConnected();
        if (!web.testing()) {
            offer = null;
            boolean reload;
            try {
                byte[] raw = NativeUpdate.download(peer, "/updates/manifest", SignedUpdate.MAX_MANIFEST);
                SignedUpdate release = raw == null ? null : web.verify(raw);
                if (release != null) {
                    if (release.offersApk()) offer = new NativeUpdate(peer, release.apk);
                    else if (release.bridge != BuildConfig.UI_BRIDGE)
                        notice("This host needs a different companion version. Check the desktop release.");
                }
                reload = web.sync(release, (path, limit) -> NativeUpdate.download(peer, path, limit));
            } catch (Exception invalid) {
                notice("Couldn’t verify or load this update. Keeping your previous editor.");
                try {
                    reload = web.sync(null, null);
                } catch (Exception unavailable) {
                    reload = false;
                }
            }
            if (reload) {
                runOnUiThread(() -> {
                    if (!isDestroyed()) browser.postDelayed(watchdog, 35000);
                });
                return true;
            }
        }
        NativeUpdate fallback = offer;
        offer = null;
        runOnUiThread(() -> checkRelease(fallback));
        return false;
    }

    // Don't hold up local pairing or the editor while checking the public release.
    // A debug APK has a different signer, so it can only use host editor updates.
    private void checkRelease(NativeUpdate fallback) {
        if (BuildConfig.DEBUG || isDestroyed() || isFinishing()) return;
        hostFallback = fallback;
        if (checkingRelease) return;
        checkingRelease = true;
        commands.execute(() -> {
            try {
                SignedUpdate latest = GitHubRelease.latest(web);
                runOnUiThread(() -> {
                    checkingRelease = false;
                    if (latest.offersApk()) prompt(new NativeUpdate(null, latest.apk));
                });
            } catch (Exception unavailable) {
                runOnUiThread(() -> {
                    checkingRelease = false;
                    if (hostFallback != null) prompt(hostFallback);
                });
            }
        });
    }

    private void restoreEditor() {
        if (!web.testing()) return;
        try {
            web.rollback();
        } catch (Exception ignored) {
            // Even if removing a corrupt cache pointer fails, return to the APK.
        }
        notice("The updated editor didn’t start. Restoring the previous editor.");
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) browser.reload();
        });
    }

    private void prompt(NativeUpdate update) {
        if (isDestroyed() || isFinishing() || waitingForPermission != null
                || !update.available(desktop) || update.apk.versionCode <= offeredVersion) return;
        offeredVersion = update.apk.versionCode;
        boolean allowed = getPackageManager().canRequestPackageInstalls();
        new AlertDialog.Builder(this, lightTheme ? android.R.style.Theme_Material_Light_Dialog_Alert
                : android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Update Widixo to " + update.apk.version + "?")
                .setMessage(allowed ? "Android will ask you to confirm installation."
                        : "Allow installs from Widixo in Android settings, then return to confirm.")
                .setNegativeButton("Later", null)
                .setPositiveButton(allowed ? "Update" : "Open settings", (dialog, choice) -> {
                    if (allowed) install(update);
                    else {
                        try {
                            waitingForPermission = update;
                            startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())), INSTALL_PERMISSION);
                        } catch (RuntimeException e) {
                            waitingForPermission = null;
                            notice("Open Android settings to allow installations from Widixo.");
                        }
                    }
                }).show();
    }

    private void install(NativeUpdate update) {
        notice("Downloading and verifying the companion update…");
        transfers.execute(() -> {
            try {
                update.install(getApplicationContext(), desktop);
            } catch (Exception error) {
                notice("Couldn’t verify or install the update. Reopen Widixo to try again.");
            }
        });
    }

    private void pick(Documents files) {
        if (isDestroyed()) return;
        if (pending != null || skillPicker != null) {
            reply(files.requestId, false, "Finish choosing a file first.");
            return;
        }
        try {
            pending = files;
            startActivityForResult(files.picker(), PICK_DOCUMENT);
        } catch (Exception e) {
            pending = null;
            reject(files.requestId, e);
        }
    }

    private void finishSkill(Uri uri) {
        ValueCallback<Uri[]> callback = skillPicker;
        skillPicker = null;
        skillPeer = null;
        if (callback != null) callback.onReceiveValue(uri == null ? null : new Uri[]{uri});
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == PICK_SKILL) {
            Uri selected = result == RESULT_OK && data != null ? data.getData() : null;
            try {
                if (selected == null || !"content".equals(selected.getScheme())
                        || !LocalWeb.HOME.equals(browser.getUrl()) || skillPeer != desktop.requireConnected())
                    selected = null;
            } catch (java.io.IOException disconnected) {
                selected = null;
            }
            finishSkill(selected);
            return;
        }
        if (code == INSTALL_PERMISSION && waitingForPermission != null) {
            NativeUpdate update = waitingForPermission;
            waitingForPermission = null;
            if (getPackageManager().canRequestPackageInstalls()) install(update);
            else notice("Installation permission was not granted. Your current version is unchanged.");
            return;
        }
        if (code != PICK_DOCUMENT || pending == null) return;
        Documents files = pending;
        pending = null;
        if (result != RESULT_OK || data == null) reply(files.requestId, true, false);
        else submit(transfers, files.requestId, () -> files.transfer(getContentResolver(), data, desktop));
    }

    private void submit(ExecutorService queue, String id, Callable<Object> work) {
        queue.execute(() -> {
            try {
                reply(id, true, work.call());
            } catch (Exception e) {
                reject(id, e);
            }
        });
    }

    private void reject(String id, Exception error) {
        String message = error.getMessage();
        if (error instanceof SSLException) message = "Couldn’t verify this desktop. Check its address and pair again.";
        if (error instanceof ConnectException || error instanceof SocketTimeoutException)
            message = "Can’t reach Widixo. Check the network and desktop listener.";
        reply(id, false, message == null ? "Desktop request failed." : message);
    }

    private void reply(String id, boolean ok, Object value) {
        // Parse as data so host-controlled strings can never become JavaScript source.
        String json = new JSONArray().put(id).put(ok).put(value == null ? JSONObject.NULL : value).toString();
        String literal = JSONObject.quote(json).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        runOnUiThread(() -> {
            if (!isDestroyed() && LocalWeb.HOME.equals(browser.getUrl())) {
                browser.evaluateJavascript("window.cutlineReply?.(...JSON.parse(" + literal + "))", null);
            }
        });
    }

    @Override protected void onPause() {
        notifications.background(desktop);
        browser.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        notifications.foreground();
        browser.onResume();
    }

    @Override protected void onDestroy() {
        finishSkill(null);
        browser.removeCallbacks(watchdog);
        pairing.shutdownNow();
        notifications.close();
        events.shutdownNow();
        commands.shutdownNow();
        transfers.shutdownNow();
        browser.removeJavascriptInterface("CutlineAndroid");
        ((ViewGroup) browser.getParent()).removeView(browser);
        browser.destroy();
        super.onDestroy();
    }
}
