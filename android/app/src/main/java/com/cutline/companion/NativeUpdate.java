package com.cutline.companion;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;

import javax.net.ssl.HttpsURLConnection;

/** Called only from the native update confirmation. No URL or APK comes from the WebView. */
final class NativeUpdate {
    // Null only for a signed public GitHub release, which can install without a desktop.
    private final Peer source;
    final SignedUpdate.Apk apk;

    NativeUpdate(Peer source, SignedUpdate.Apk apk) {
        this.source = source;
        this.apk = apk;
    }

    boolean available(Desktop desktop) {
        if (source == null) return true;
        try {
            return desktop.requireConnected() == source;
        } catch (IOException disconnected) {
            return false;
        }
    }

    static byte[] download(Peer peer, String path, int limit) throws Exception {
        HttpsURLConnection request = peer.open(path, 15000);
        try {
            int status = request.getResponseCode();
            if (status == 404 && path.equals("/updates/manifest")) return null;
            if (status != 200 || request.getContentLengthLong() > limit)
                throw new IOException("Could not fetch the update.");
            return SignedUpdate.read(request.getInputStream(), limit);
        } finally {
            request.disconnect();
        }
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= 28)
            return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        return info.signatures;
    }

    @SuppressWarnings("deprecation")
    private void verifyPackage(Context context, byte[] bytes) throws Exception {
        PackageManager manager = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        File file = File.createTempFile("companion-", ".apk", context.getCacheDir());
        try {
            Files.write(file.toPath(), bytes);
            PackageInfo installed = manager.getPackageInfo(context.getPackageName(), flags);
            PackageInfo next = manager.getPackageArchiveInfo(file.getAbsolutePath(), flags);
            if (next == null || !installed.packageName.equals(next.packageName))
                throw new IOException("Wrong package.");
            long version = Build.VERSION.SDK_INT >= 28 ? next.getLongVersionCode() : next.versionCode;
            Signature[] trusted = signers(installed);
            if (version != apk.versionCode || version <= BuildConfig.VERSION_CODE
                    || !apk.version.equals(next.versionName) || trusted == null || trusted.length == 0
                    || !Arrays.equals(trusted, signers(next)))
                throw new IOException("Unexpected companion signature or version.");
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    void install(Context context, Desktop desktop) throws Exception {
        if (!context.getPackageManager().canRequestPackageInstalls()
                || !available(desktop)) throw new IOException("Update interrupted.");
        byte[] bytes = source == null ? GitHubRelease.download(apk) : download(source, "/updates/apk", apk.size);
        if (!apk.matches(bytes)) throw new IOException("Incorrect update file.");
        verifyPackage(context, bytes);

        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams options = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        options.setAppPackageName(context.getPackageName());
        options.setSize(bytes.length);
        if (Build.VERSION.SDK_INT >= 31)
            options.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id = installer.createSession(options);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream stream = session.openWrite("base.apk", 0, bytes.length)) {
                stream.write(bytes);
                session.fsync(stream);
            }
            // The installer fills in the status and confirmation intent. The target is private.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent result = PendingIntent.getBroadcast(context, id,
                    new Intent(context, InstallResult.class), flags);
            if (Thread.currentThread().isInterrupted() || !available(desktop))
                throw new IOException("Update interrupted.");
            session.commit(result.getIntentSender());
        } catch (Exception error) {
            installer.abandonSession(id);
            throw error;
        }
    }
}
