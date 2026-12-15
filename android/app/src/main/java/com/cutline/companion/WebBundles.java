package com.cutline.companion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One app-private store of content-addressed blobs. Only a signed manifest maps URLs to blobs.
 * Calls that change the active bundle run on the serial pairing executor. WebView reads concurrently. */
final class WebBundles {
    interface Assets { InputStream open(String path) throws IOException; }
    interface Fetch { byte[] download(String path, int limit) throws Exception; }

    private final Path root;
    private final Assets packaged;
    private final Path installed;
    private final Path attempted;
    private volatile SignedUpdate active;
    private SignedUpdate fallback;
    private boolean testing;

    WebBundles(Path root, Assets packaged) {
        this.root = root;
        this.packaged = packaged;
        installed = root.resolve("current");
        attempted = root.resolve("attempted");
    }

    InputStream open(String path) throws Exception {
        SignedUpdate bundle = active;
        if (bundle == null) return packaged.open("web/" + path);
        SignedUpdate.Asset asset = bundle.files.get(path);
        if (asset == null) throw new IOException("Unlisted interface file.");
        byte[] bytes = read(root.resolve(asset.digest), asset.size);
        if (!asset.matches(bytes)) throw new IOException("Damaged interface file.");
        return new ByteArrayInputStream(bytes);
    }

    SignedUpdate verify(byte[] manifest) throws Exception {
        return SignedUpdate.verify(manifest, SignedUpdate.read(packaged.open("web-key.der"), 4096));
    }

    private static byte[] read(Path file, int limit) throws IOException {
        return SignedUpdate.read(Files.newInputStream(file), limit);
    }

    private static void replace(Path file, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(file.getParent(), "stage-", ".tmp");
        try {
            Files.write(tmp, bytes);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void stage(SignedUpdate bundle, Fetch fetch) throws Exception {
        for (Map.Entry<String, SignedUpdate.Asset> entry : bundle.files.entrySet()) {
            SignedUpdate.Asset asset = entry.getValue();
            Path destination = root.resolve(asset.digest);
            if (Files.isRegularFile(destination) && Files.size(destination) == asset.size
                    && asset.matches(read(destination, asset.size))) continue;
            byte[] bytes;
            try {
                bytes = SignedUpdate.read(packaged.open("web/" + entry.getKey()), asset.size);
            } catch (IOException missing) {
                bytes = null;
            }
            if (bytes == null || !asset.matches(bytes)) {
                if (fetch == null) throw new IOException("Missing cached interface file.");
                bytes = fetch.download("/updates/files/" + asset.digest, asset.size);
                if (!asset.matches(bytes)) throw new IOException("Damaged update download.");
            }
            replace(destination, bytes);
        }
    }

    // Incomplete releases can never displace the committed signed manifest. A rejected
    // revision stays quarantined even if Android killed the app during its trial launch.
    boolean sync(SignedUpdate release, Fetch fetch) throws Exception {
        if (testing) return false;
        Files.createDirectories(root);
        long high = Files.exists(attempted)
                ? Long.parseLong(new String(read(attempted, 32), StandardCharsets.US_ASCII)) : 0;
        SignedUpdate stable = active;
        if (stable == null && Files.isRegularFile(installed)) {
            try {
                SignedUpdate saved = verify(read(installed, SignedUpdate.MAX_MANIFEST));
                if (saved.bridge == BuildConfig.UI_BRIDGE && saved.revision > BuildConfig.UI_REVISION)
                    stable = saved;
            } catch (Exception damaged) {
                // The independent high-water mark still prevents loading an older release.
                Files.deleteIfExists(installed);
            }
        }
        long minimum = Math.max(BuildConfig.UI_REVISION, stable == null ? 0 : stable.revision);
        boolean newer = release != null && release.bridge == BuildConfig.UI_BRIDGE
                && release.revision > Math.max(minimum, high);
        SignedUpdate next = newer ? release : stable;
        if (next == null || active == next) return false;
        stage(next, release != null && release.revision == next.revision ? fetch : null);
        if (newer) replace(attempted, Long.toString(next.revision).getBytes(StandardCharsets.US_ASCII));
        fallback = newer ? stable : null;
        testing = true;
        active = next;
        return true;
    }

    boolean testing() { return testing; }

    void confirm() throws IOException {
        if (!testing) return;
        replace(installed, active.signed);
        testing = false;
        fallback = null;
        // Keep the previous blobs until the replacement has rendered a real project.
        Set<String> live = new HashSet<>();
        for (SignedUpdate.Asset asset : active.files.values()) live.add(asset.digest);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(root)) {
            for (Path path : files) {
                String name = path.getFileName().toString();
                if (name.matches("[a-f0-9]{64}") && !live.contains(name)) Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Stale cache data does not invalidate a successful activation.
        }
    }

    boolean rollback() throws IOException {
        if (!testing) return false;
        testing = false;
        active = fallback;
        fallback = null;
        if (active != null) {
            try {
                stage(active, null);
            } catch (Exception unavailable) {
                active = null;
            }
        }
        if (active == null) Files.deleteIfExists(installed);
        return true;
    }
}
