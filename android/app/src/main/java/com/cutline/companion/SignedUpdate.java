package com.cutline.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** TLS identifies the paired desktop. Only the separate release key may authorize new code. */
final class SignedUpdate {
    static final int MAX_MANIFEST = 256 * 1024;
    private static final int MAX_UI = 32 * 1024 * 1024;
    private static final int MAX_ASSET = 8 * 1024 * 1024;
    final long revision;
    final String version;
    final int bridge;
    final byte[] signed;
    final Map<String, Asset> files = new HashMap<>();
    final Apk apk;

    static SignedUpdate verify(byte[] signed, byte[] publicKey) throws Exception {
        if (signed.length > MAX_MANIFEST) throw new IOException("Update manifest is too large.");
        JSONObject envelope = new JSONObject(new String(signed, StandardCharsets.UTF_8));
        byte[] payload = Base64.getDecoder().decode(envelope.getString("payload"));
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(publicKey)));
        verifier.update(payload);
        if (!verifier.verify(Base64.getDecoder().decode(envelope.getString("signature"))))
            throw new IOException("Untrusted update signature.");
        return new SignedUpdate(signed, new JSONObject(new String(payload, StandardCharsets.UTF_8)));
    }

    private SignedUpdate(byte[] signed, JSONObject meta) throws Exception {
        this.signed = signed;
        revision = meta.getLong("revision");
        version = meta.getString("version");
        bridge = meta.getInt("bridge");
        if (meta.getInt("schema") != 1 || revision <= 0 || bridge <= 0)
            throw new IOException("Unsupported release.");
        apk = meta.isNull("apk") ? null : new Apk(meta.getJSONObject("apk"));
        // A future bridge can use a new layout. We can still offer its signed APK.
        if (bridge != BuildConfig.UI_BRIDGE) return;
        JSONArray entries = meta.getJSONArray("files");
        if (entries.length() > 512) throw new IOException("Too many interface files.");
        int remaining = MAX_UI;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            String path = entry.getString("path");
            if (!path.equals("index.html") && !path.matches("assets/[A-Za-z0-9_.-]+\\.(js|css|woff2|png|svg)"))
                throw new IOException("Unsupported interface file.");
            Asset asset = new Asset(entry, Math.min(MAX_ASSET, remaining));
            remaining -= asset.size;
            if (files.put(path, asset) != null) throw new IOException("Duplicate interface file.");
        }
        if (!files.containsKey("index.html")) throw new IOException("Missing interface entry.");
    }

    boolean offersApk() {
        return apk != null && apk.versionCode > BuildConfig.VERSION_CODE;
    }

    static class Asset {
        final String digest;
        final int size;

        Asset(JSONObject item, int limit) throws Exception {
            digest = item.getString("sha256");
            long length = item.getLong("size");
            if (!digest.matches("[a-f0-9]{64}") || length <= 0 || length > limit)
                throw new IOException("Invalid update data.");
            size = (int) length;
        }

        boolean matches(byte[] bytes) throws Exception {
            if (bytes.length != size) return false;
            return Peer.hex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(digest);
        }
    }

    static final class Apk extends Asset {
        final int versionCode;
        final String version;

        Apk(JSONObject item) throws Exception {
            super(item, 32 * 1024 * 1024);
            versionCode = item.getInt("versionCode");
            version = item.getString("version");
            if (versionCode <= 0 || !version.matches("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}"))
                throw new IOException("Invalid companion version.");
        }
    }

    static byte[] read(InputStream source, int limit) throws IOException {
        try (InputStream in = source; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Update interrupted.");
                if (bytes.size() + n > limit) throw new IOException("Update exceeds expected size.");
                bytes.write(buffer, 0, n);
            }
            return bytes.toByteArray();
        }
    }
}
