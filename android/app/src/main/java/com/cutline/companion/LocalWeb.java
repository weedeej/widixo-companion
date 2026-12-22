package com.cutline.companion;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;

/** No request falls through to WebView networking, including misses and media errors. */
final class LocalWeb extends WebViewClient {
    static final String HOME = "https://cutline.local/";
    private static final String CSP = "default-src 'none'; script-src https://cutline.local/assets/; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self'; "
            + "font-src 'self' data:; connect-src 'self'; base-uri 'none'; object-src 'none'; "
            + "frame-ancestors 'none'; frame-src 'none'; worker-src 'none'; form-action 'none'";
    private final WebBundles assets;
    private final Desktop desktop;

    LocalWeb(WebBundles assets, Desktop desktop) {
        this.assets = assets;
        this.desktop = desktop;
    }

    @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        // Only a tapped npm package link may leave the signed editor. The foreign
        // page must never load in the WebView that owns the native bridge.
        Uri uri = request.getUrl();
        if (request.isForMainFrame() && request.hasGesture() && request.getMethod().equals("GET")
                && HOME.equals(view.getUrl())
                && uri.toString().matches("https://www[.]npmjs[.]com/package/(?:@[a-z0-9][a-z0-9._-]*/)?[a-z0-9][a-z0-9._-]*")) {
            try {
                view.getContext().startActivity(new Intent(Intent.ACTION_VIEW, uri)
                        .addCategory(Intent.CATEGORY_BROWSABLE));
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                Toast.makeText(view.getContext(), "Couldn’t open the browser.", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        // The UI reloads its single packaged document after forget/reconnect.
        return !request.isForMainFrame() || !request.getMethod().equals("GET")
                || !HOME.equals(uri.toString());
    }

    @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri uri = request.getUrl();
        if (!request.getMethod().equals("GET") || !"https".equals(uri.getScheme())
                || !"cutline.local".equals(uri.getEncodedAuthority())) return blocked();
        String path = uri.getEncodedPath();
        try {
            if (request.isForMainFrame()) {
                if (!HOME.equals(uri.toString())) return blocked();
                Map<String, String> headers = headers();
                headers.put("Content-Security-Policy", CSP);
                return new WebResourceResponse("text/html", "UTF-8", 200, "OK", headers,
                        assets.open("index.html"));
            }
            if (path != null && path.matches("/assets/[A-Za-z0-9_.-]+\\.(js|css|woff2|png|svg)")) {
                String mime = switch (path.substring(path.lastIndexOf('.') + 1)) {
                    case "js" -> "text/javascript";
                    case "css" -> "text/css";
                    case "woff2" -> "font/woff2";
                    case "png" -> "image/png";
                    default -> "image/svg+xml";
                };
                return new WebResourceResponse(mime, mime.startsWith("text/") ? "UTF-8" : null,
                        200, "OK", headers(), assets.open(path.substring(1)));
            }
            if (path != null && path.matches("/media/[a-f0-9]{64}")) {
                String range = null;
                for (Map.Entry<String, String> h : request.getRequestHeaders().entrySet()) {
                    if (h.getKey().equalsIgnoreCase("Range")) range = h.getValue();
                }
                return media(path.substring(7), range);
            }
        } catch (Exception ignored) {
            // Fail closed. Never let a local URL resolve through DNS on an error.
        }
        return blocked();
    }

    private WebResourceResponse media(String key, String range) throws Exception {
        HttpsURLConnection request = Desktop.media(desktop.requireConnected(), key, range);
        try {
            int code = request.getResponseCode();
            String mime = request.getContentType();
            if (mime == null) mime = "application/octet-stream";
            mime = mime.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            if (!mime.matches("(image|audio|video)/[a-z0-9.+-]+")) mime = "application/octet-stream";
            Map<String, String> headers = headers();
            headers.put("Content-Security-Policy", "default-src 'none'; sandbox");
            // WebView supplies the MIME type and derives Content-Length from the stream.
            for (String field : new String[]{"Accept-Ranges", "Content-Range"}) {
                String value = request.getHeaderField(field);
                if (value != null) headers.put(field, value);
            }
            InputStream body = new FilterInputStream(request.getInputStream()) {
                @Override public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        request.disconnect();
                    }
                }
            };
            String contentRange = headers.get("Content-Range");
            if ((code == 206) != (contentRange != null)) throw new IOException("Missing media range.");
            long length = request.getContentLengthLong();
            MediaStream stream = new MediaStream(body, length, contentRange);
            // InputStream.available() cannot represent resources larger than 2 GiB.
            if (stream.available() == 0) headers.put("Content-Length", Long.toString(length));
            return new WebResourceResponse(mime, null, code, code == 206 ? "Partial Content" : "OK", headers, stream);
        } catch (Exception e) {
            request.disconnect();
            throw e;
        }
    }

    private static Map<String, String> headers() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("X-Content-Type-Options", "nosniff");
        return headers;
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", headers(),
                new ByteArrayInputStream(new byte[0]));
    }
}
