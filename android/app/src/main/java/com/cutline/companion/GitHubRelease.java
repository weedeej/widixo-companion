package com.cutline.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/** Public release traffic never uses Peer.open, its pinned desktop TLS context or pairing token. */
final class GitHubRelease {
    private static final String REPO = "weedeej/widixo-companion";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String DOWNLOAD = "https://github.com/" + REPO + "/releases/download/v";

    private static byte[] get(String url, int limit) throws Exception {
        URL destination = new URL(url);
        boolean asset = url.startsWith(DOWNLOAD);
        while (true) {
            HttpsURLConnection connection = (HttpsURLConnection) destination.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "Widixo-Companion");
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setConnectTimeout(6500);
            connection.setReadTimeout(15000);
            try {
                int status = connection.getResponseCode();
                if (status == 302 && asset) {
                    destination = new URL(connection.getHeaderField("Location"));
                    if (!"https".equals(destination.getProtocol()) || destination.getUserInfo() != null
                            || destination.getPort() != -1
                            || !"release-assets.githubusercontent.com".equals(destination.getHost())
                            || !destination.getPath().startsWith("/github-production-release-asset/"))
                        throw new IOException("Unexpected GitHub asset redirect.");
                    asset = false;
                    continue;
                }
                if (status != 200 || connection.getContentLengthLong() > limit)
                    throw new IOException("Could not fetch the release.");
                return SignedUpdate.read(connection.getInputStream(), limit);
            } finally {
                connection.disconnect();
            }
        }
    }

    private static String apkName(String version) {
        return "Widixo-Companion-" + version + ".apk";
    }

    private static JSONObject asset(JSONArray assets, String name, String url) throws Exception {
        JSONObject result = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject item = assets.getJSONObject(i);
            if (!name.equals(item.getString("name"))) continue;
            if (result != null || !url.equals(item.getString("browser_download_url"))
                    || !"uploaded".equals(item.getString("state")))
                throw new IOException("Unexpected release asset.");
            result = item;
        }
        if (result == null) throw new IOException("Incomplete release.");
        return result;
    }

    static SignedUpdate latest(WebBundles web) throws Exception {
        return latest(web, GitHubRelease::get);
    }

    static SignedUpdate latest(WebBundles web, WebBundles.Fetch fetch) throws Exception {
        JSONObject release = new JSONObject(new String(fetch.download(LATEST, SignedUpdate.MAX_MANIFEST),
                StandardCharsets.UTF_8));
        String tag = release.getString("tag_name");
        if (release.getBoolean("draft") || release.getBoolean("prerelease")
                || !tag.matches("v[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}"))
            throw new IOException("Expected a stable Widixo release.");
        String version = tag.substring(1);
        String base = DOWNLOAD + version + "/";
        JSONArray assets = release.getJSONArray("assets");
        String manifest = base + "companion-update.json";
        asset(assets, "companion-update.json", manifest);
        SignedUpdate update = web.verify(fetch.download(manifest, SignedUpdate.MAX_MANIFEST));
        String name = apkName(version);
        JSONObject apk = asset(assets, name, base + name);
        if (update.apk == null || !version.equals(update.version) || !version.equals(update.apk.version)
                || apk.getLong("size") != update.apk.size
                || !("sha256:" + update.apk.digest).equals(apk.getString("digest")))
            throw new IOException("Release does not match the signed update.");
        return update;
    }

    static byte[] download(SignedUpdate.Apk apk) throws Exception {
        return get(DOWNLOAD + apk.version + "/" + apkName(apk.version), apk.size);
    }
}
