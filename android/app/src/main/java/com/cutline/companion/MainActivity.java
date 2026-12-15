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
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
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
    private final ExecutorService pairing = Executors.newSingleThreadExecutor();
    private final ExecutorService events = Executors.newSingleThreadExecutor();
    private final ExecutorService commands = Executors.newFixedThreadPool(4);
    private final ExecutorService transfers = Executors.newSingleThreadExecutor();
    private WebView browser;
    private Desktop desktop;
    private Documents pending;
    private WebBundles web;
    private SignedUpdate.Apk offer;
    private NativeUpdate waitingForPermission;
    private final Runnable watchdog = () -> pairing.execute(this::restoreEditor);

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        desktop = new Desktop(this);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(getColor(R.color.background));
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
        browser.setBackgroundColor(getColor(R.color.background));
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
            @Override public Bitmap getDefaultVideoPoster() {
                // Avoid the WebView play glyph obscuring the editor during a seek.
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        });
        browser.addJavascriptInterface(new Bridge(), "CutlineAndroid");

        frame.addView(browser, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        setContentView(frame);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
        browser.loadUrl(LocalWeb.HOME);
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

    private final class Bridge {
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
                    case "events" -> submit(events, id, () -> desktop.events(args.getLong("since")));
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
                    if (release.offersApk()) offer = release.apk;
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
        if (offer != null) {
            NativeUpdate update = new NativeUpdate(peer, offer);
            offer = null;
            runOnUiThread(() -> prompt(update));
        }
        return false;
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
        if (isDestroyed() || isFinishing() || waitingForPermission != null) return;
        boolean allowed = getPackageManager().canRequestPackageInstalls();
        new AlertDialog.Builder(this)
                .setTitle("Update Widixo to " + update.apk.version + "?")
                .setMessage("Your paired desktop has a new Android companion. "
                        + (allowed ? "Android will ask you to confirm installation."
                        : "Allow installs from Widixo in Android settings, then return to confirm."))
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
                notice("Couldn’t verify or install the update. Reconnect to try again.");
            }
        });
    }

    private void pick(Documents files) {
        if (isDestroyed()) return;
        if (pending != null) {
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

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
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
        browser.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        browser.onResume();
    }

    @Override protected void onDestroy() {
        browser.removeCallbacks(watchdog);
        pairing.shutdownNow();
        events.shutdownNow();
        commands.shutdownNow();
        transfers.shutdownNow();
        browser.removeJavascriptInterface("CutlineAndroid");
        ((ViewGroup) browser.getParent()).removeView(browser);
        browser.destroy();
        super.onDestroy();
    }
}
