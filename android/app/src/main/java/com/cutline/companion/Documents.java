package com.cutline.companion;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import javax.net.ssl.HttpsURLConnection;

/** One system document picker at a time. No storage permissions or paths cross into the UI. */
final class Documents {
    final String requestId;
    private final Peer peer;
    private final JSONObject args;
    private final boolean save;

    Documents(String requestId, Peer peer, String action, JSONObject args) {
        this.requestId = requestId;
        this.peer = peer;
        this.args = args;
        save = action.equals("save");
    }

    Intent picker() throws Exception {
        if (save) {
            String name = safeName(args.getString("name"));
            String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            return new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(mime == null ? "application/octet-stream" : mime)
                    .putExtra(Intent.EXTRA_TITLE, name);
        }
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*", "image/*"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, !args.has("id"));
    }

    boolean transfer(ContentResolver resolver, Intent selection, Desktop desktop) throws Exception {
        Set<Uri> files = new LinkedHashSet<>();
        if (selection.getData() != null) files.add(selection.getData());
        ClipData clips = selection.getClipData();
        if (clips != null) {
            for (int i = 0; i < clips.getItemCount(); i++) files.add(clips.getItemAt(i).getUri());
        }
        if (files.isEmpty()) return false;
        if ((save || args.has("id")) && files.size() != 1) throw new IOException("Choose one document.");
        for (Uri uri : files) {
            if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()))
                throw new IOException("Choose a document from the Android picker.");
            if (desktop.requireConnected() != peer) throw new IOException("The paired desktop changed.");
            if (save) download(resolver, uri);
            else upload(resolver, uri);
        }
        return true;
    }

    private void download(ContentResolver resolver, Uri uri) throws Exception {
        HttpsURLConnection request = Desktop.media(peer, args.getString("key"), null);
        try (InputStream input = request.getInputStream();
             OutputStream out = resolver.openOutputStream(uri, "w")) {
            Desktop.copy(input, out);
        } finally {
            request.disconnect();
        }
    }

    private void upload(ContentResolver resolver, Uri uri) throws Exception {
        String name = "media";
        long size = -1;
        String[] fields = {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        try (Cursor info = resolver.query(uri, fields, null, null, null)) {
            if (info != null && info.moveToFirst()) {
                if (!info.isNull(0)) name = safeName(info.getString(0));
                if (!info.isNull(1)) size = info.getLong(1);
            }
        }
        String path = "/upload?projectId=" + Uri.encode(args.getString("projectId")) + "&name=" + Uri.encode(name);
        if (args.has("id")) path += "&id=" + Uri.encode(args.getString("id"));
        HttpsURLConnection request = peer.open(path, 120000);
        try {
            request.setDoOutput(true);
            request.setRequestMethod("POST");
            request.setRequestProperty("Content-Type", "application/octet-stream");
            if (size >= 0) request.setFixedLengthStreamingMode(size);
            else request.setChunkedStreamingMode(64 * 1024);
            try (InputStream in = resolver.openInputStream(uri); OutputStream out = request.getOutputStream()) {
                Desktop.copy(in, out);
            }
            Desktop.result(request);
        } finally {
            request.disconnect();
        }
    }

    private static String safeName(String name) {
        name = name.replaceAll("[/\\\\\\p{Cntrl}]", "_").trim();
        return name.isEmpty() || name.equals(".") || name.equals("..") ? "media" : name;
    }
}
