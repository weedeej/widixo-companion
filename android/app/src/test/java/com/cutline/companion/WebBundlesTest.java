package com.cutline.companion;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class WebBundlesTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private KeyPair key;
    private final AtomicInteger downloads = new AtomicInteger();
    private static final long CURRENT = BuildConfig.UI_REVISION;
    private static final int NATIVE = BuildConfig.VERSION_CODE;
    private static final int BRIDGE = BuildConfig.UI_BRIDGE;

    @Before public void createSigningKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        key = generator.generateKeyPair();
    }

    private WebBundles device() {
        return new WebBundles(folder.getRoot().toPath(), name -> {
            if (name.equals("web-key.der")) return new ByteArrayInputStream(key.getPublic().getEncoded());
            if (name.equals("web/index.html")) return new ByteArrayInputStream(bytes("built-in"));
            if (name.equals("web/assets/base.js")) return new ByteArrayInputStream(bytes("base script"));
            throw new FileNotFoundException(name);
        });
    }

    private byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private JSONObject asset(String value) throws Exception {
        byte[] data = bytes(value);
        String digest = Peer.hex(MessageDigest.getInstance("SHA-256").digest(data));
        return new JSONObject().put("sha256", digest).put("size", data.length);
    }

    private JSONObject release(long revision) throws Exception {
        JSONArray files = new JSONArray()
                .put(asset("editor " + revision).put("path", "index.html"))
                .put(asset("base script").put("path", "assets/base.js"))
                .put(asset("additional code").put("path", "assets/tool.js"));
        return new JSONObject().put("schema", 1).put("bridge", BRIDGE).put("revision", revision)
                .put("version", "0.6.1").put("files", files)
                .put("apk", asset("apk").put("version", "0.6.1").put("versionCode", NATIVE));
    }

    private byte[] sign(JSONObject release) throws Exception {
        byte[] data = bytes(release.toString());
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(key.getPrivate());
        signer.update(data);
        Base64.Encoder encode = Base64.getEncoder();
        return bytes(new JSONObject().put("payload", encode.encodeToString(data))
                .put("signature", encode.encodeToString(signer.sign())).toString());
    }

    private JSONObject github(JSONObject manifest) throws Exception {
        String version = manifest.getString("version");
        String base = "https://github.com/weedeej/widixo-companion/releases/download/v" + version + "/";
        String apk = "Widixo-Companion-" + version + ".apk";
        return new JSONObject().put("tag_name", "v" + version).put("draft", false).put("prerelease", false)
                .put("assets", new JSONArray()
                        .put(new JSONObject().put("name", "companion-update.json").put("state", "uploaded")
                                .put("browser_download_url", base + "companion-update.json"))
                        .put(new JSONObject().put("name", apk).put("state", "uploaded")
                                .put("browser_download_url", base + apk)
                                .put("size", manifest.getJSONObject("apk").getInt("size"))
                                .put("digest", "sha256:" + manifest.getJSONObject("apk").getString("sha256"))));
    }

    private SignedUpdate check(JSONObject metadata, byte[] manifest) throws Exception {
        return GitHubRelease.latest(device(), (url, limit) -> {
            if (url.equals("https://api.github.com/repos/weedeej/widixo-companion/releases/latest"))
                return bytes(metadata.toString());
            if (url.equals("https://github.com/weedeej/widixo-companion/releases/download/"
                    + metadata.getString("tag_name") + "/companion-update.json")) return manifest;
            throw new AssertionError("Unexpected release URL " + url);
        });
    }

    @Test public void publicRelease() throws Exception {
        JSONObject manifest = release(CURRENT + 2).put("version", "0.11.6");
        JSONObject apk = manifest.getJSONObject("apk").put("version", "0.11.6").put("versionCode", NATIVE + 2);
        SignedUpdate latest = check(github(manifest), sign(manifest));
        assertTrue(latest.offersApk());
        assertEquals("0.11.6", latest.apk.version);
        assertTrue(latest.apk.matches(bytes("apk")));
        assertFalse(latest.apk.matches(bytes("bad")));
        for (int installedOrOlder : new int[]{NATIVE, NATIVE - 1}) {
            apk.put("versionCode", installedOrOlder);
            assertFalse(check(github(manifest), sign(manifest)).offersApk());
        }

        // Opt into a live release check only after the release has been published.
        String expected = System.getenv("WIDIXO_VERIFY_RELEASE");
        if (expected != null) {
            WebBundles installed = new WebBundles(folder.getRoot().toPath(),
                    name -> Files.newInputStream(Paths.get("../../dist", name)));
            SignedUpdate published = GitHubRelease.latest(installed);
            assertEquals(expected, published.apk.version);
            assertTrue(published.apk.matches(GitHubRelease.download(published.apk)));
        }
    }

    @Test public void rejectUnpublishedMismatchedAndUntrustedGitHubReleases() throws Exception {
        JSONObject manifest = release(CURRENT + 2);
        byte[] signed = sign(manifest);
        assertThrows(IOException.class, () -> check(github(manifest).put("prerelease", true), signed));
        assertThrows(IOException.class, () -> check(github(manifest).put("draft", true), signed));
        JSONObject bad = github(manifest);
        bad.getJSONArray("assets").getJSONObject(1).put("digest", "sha256:wrong");
        assertThrows(IOException.class, () -> check(bad, signed));
        assertThrows(IOException.class, () -> check(github(manifest), sign(manifest.put("version", "0.6.2"))));
        JSONObject envelope = new JSONObject(new String(signed, StandardCharsets.UTF_8));
        envelope.put("payload", Base64.getEncoder().encodeToString(bytes(manifest.toString())));
        assertThrows(IOException.class, () -> check(github(manifest), bytes(envelope.toString())));
    }

    private boolean sync(WebBundles client, long revision) throws Exception {
        SignedUpdate update = client.verify(sign(release(revision)));
        assertFalse(update.offersApk());
        return client.sync(update, (path, limit) -> {
            downloads.incrementAndGet();
            for (String value : new String[]{"editor " + revision, "additional code"})
                if (path.equals("/updates/files/" + asset(value).getString("sha256"))) return bytes(value);
            throw new AssertionError("Unexpected transfer " + path);
        });
    }

    @Test public void onlyChangedFilesTransferAndVerifiedEditorSurvivesRestarts() throws Exception {
        WebBundles client = device();
        assertFalse(sync(client, CURRENT));
        assertTrue(sync(client, CURRENT + 1));
        assertTrue(client.testing());
        client.confirm();
        assertEquals(2, downloads.get());
        assertTrue(sync(client, CURRENT + 2));
        client.confirm();
        assertEquals(3, downloads.get());
        WebBundles restart = device();
        assertTrue(restart.sync(null, null));
        assertArrayEquals(bytes("editor " + (CURRENT + 2)), restart.open("index.html").readAllBytes());
        restart.confirm();
        assertFalse(sync(restart, CURRENT + 1));
        assertEquals(3, downloads.get());
    }

    @Test public void failedOrInterruptedBootFallsBackWithoutAReinstallLoop() throws Exception {
        WebBundles client = device();
        assertTrue(sync(client, CURRENT + 1));
        assertTrue(client.rollback());
        assertArrayEquals(bytes("built-in"), client.open("index.html").readAllBytes());
        assertFalse(sync(client, CURRENT + 1));
        assertTrue(sync(client, CURRENT + 2));
        client.confirm();
        assertTrue(sync(client, CURRENT + 3));
        WebBundles restarted = device();
        assertTrue(sync(restarted, CURRENT + 3));
        assertArrayEquals(bytes("editor " + (CURRENT + 2)), restarted.open("index.html").readAllBytes());
        restarted.confirm();
        assertFalse(sync(restarted, CURRENT + 3));
        assertTrue(sync(restarted, CURRENT + 4));
    }

    @Test public void damagedTransferOrCacheCannotExecuteOrDisplaceCurrentEditor() throws Exception {
        WebBundles client = device();
        assertTrue(sync(client, CURRENT + 1));
        client.confirm();
        SignedUpdate update = client.verify(sign(release(CURRENT + 2)));
        assertThrows(IOException.class, () -> client.sync(update, (path, limit) -> bytes("tampered")));
        assertArrayEquals(bytes("editor " + (CURRENT + 1)), client.open("index.html").readAllBytes());
        Files.write(folder.getRoot().toPath().resolve(asset("base script").getString("sha256")), bytes("bad"));
        assertThrows(IOException.class, () -> client.open("assets/base.js"));
        assertThrows(IOException.class, () -> client.open("assets/other.js"));
    }

    @Test public void signatureLimitsAndCompatibilityApplyBeforeAnyDownload() throws Exception {
        WebBundles client = device();
        JSONObject original = release(CURRENT + 1);
        JSONObject envelope = new JSONObject(new String(sign(original), StandardCharsets.UTF_8));
        envelope.put("payload", Base64.getEncoder().encodeToString(bytes(release(CURRENT + 8).toString())));
        assertThrows(IOException.class, () -> client.verify(bytes(envelope.toString())));
        original.getJSONArray("files").getJSONObject(1).put("path", "assets/../bad.js");
        assertThrows(IOException.class, () -> client.verify(sign(original)));
        assertThrows(IOException.class, () -> SignedUpdate.read(new ByteArrayInputStream(bytes("long")), 3));
        JSONObject incompatible = release(CURRENT + 3).put("bridge", BRIDGE + 1);
        incompatible.getJSONObject("apk").put("versionCode", NATIVE + 1);
        SignedUpdate update = client.verify(sign(incompatible));
        assertTrue(update.offersApk());
        assertFalse(client.sync(update, null));
    }
}
