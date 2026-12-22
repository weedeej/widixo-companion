package com.cutline.companion;

import android.content.Context;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/** Pairing transitions run in order. Commands, events and streams can proceed independently. */
final class Desktop {
    private final SavedHost saved;
    private Peer pairing;
    private boolean awaitingApproval;
    private volatile Peer connected;

    Desktop(Context context) {
        saved = new SavedHost(context);
    }

    Peer requireConnected() throws IOException {
        Peer peer = connected;
        if (peer == null) throw new IOException("Connect to the desktop first.");
        return peer;
    }

    Object pairing(String action, JSONObject args) throws Exception {
        switch (action) {
            case "resume":
                try {
                    pairing = connected == null ? saved.read().latest() : connected;
                    awaitingApproval = false;
                } catch (Exception unavailable) {
                    forget();
                    throw new IOException("Pairing couldn’t be restored. Connect to the desktop again.");
                }
                if (pairing == null) return JSONObject.NULL;
                return new JSONObject().put("address", pairing.address);
            case "connect":
                Peer candidate = Peer.fresh(args.getString("address").trim());
                json(candidate, "/pair", new JSONObject().put("name", Build.MODEL), 10000);
                pairing = candidate;
                awaitingApproval = true;
                connected = null;
                return new JSONObject().put("code", candidate.pairingCode());
            case "status":
                if (pairing == null) return new JSONObject().put("status", "denied");
                JSONObject state;
                try {
                    state = status(pairing);
                } catch (IOException failure) {
                    String presented = Peer.changedFingerprint(failure);
                    if (presented == null) throw failure;
                    connected = null;
                    // No request can leave the failed TLS handshake. Use a new
                    // connection with the exact saved pin and its own token.
                    Peer profile = awaitingApproval ? null : saved.read().match(pairing.address, presented);
                    if (profile == null) {
                        return new JSONObject().put("status", "denied").put("certificateChanged", true);
                    }
                    pairing = profile;
                    state = status(profile);
                }
                String status = state.getString("status");
                if (status.equals("connected") && connected != pairing) {
                    connected = pairing;
                    awaitingApproval = false;
                    try {
                        Pairings profiles = saved.read();
                        profiles.remember(pairing);
                        saved.write(profiles);
                    } catch (Exception unavailable) {
                        state.put("temporary", true);
                    }
                } else if (status.equals("denied")) {
                    Peer denied = pairing;
                    connected = null;
                    pairing = null;
                    awaitingApproval = false;
                    Pairings profiles = saved.read();
                    profiles.forget(denied);
                    saved.write(profiles);
                }
                return state;
            case "disconnect":
                Peer old = pairing;
                if (awaitingApproval) {
                    pairing = null;
                    awaitingApproval = false;
                } else {
                    forget();
                }
                if (old != null) {
                    try {
                        json(old, "/disconnect", new JSONObject(), 3000);
                    } catch (Exception ignored) {
                        // Unpair locally even if the desktop has already stopped serving.
                    }
                }
                return true;
            default:
                throw new IllegalArgumentException("Unknown pairing action.");
        }
    }

    private static JSONObject status(Peer peer) throws Exception {
        return (JSONObject) json(peer, "/status", null, 12000);
    }

    private void forget() {
        connected = null;
        pairing = null;
        awaitingApproval = false;
        saved.clear();
    }

    Object command(JSONObject command) throws Exception {
        // A production turn may spend 90 minutes on the host before its final review.
        // Progress and cancellation travel independently over the events and command channels.
        return json(requireConnected(), "/command", command, 120 * 60 * 1000);
    }

    Object events(long since) throws Exception {
        return json(requireConnected(), "/events?since=" + Math.max(0, since), null, 25000);
    }

    private static Object json(Peer peer, String path, JSONObject body, int timeout) throws Exception {
        HttpsURLConnection request = peer.open(path, timeout);
        try {
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                request.setDoOutput(true);
                request.setRequestMethod("POST");
                request.setRequestProperty("Content-Type", "application/json");
                request.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = request.getOutputStream()) {
                    out.write(bytes);
                }
            }
            return result(request);
        } finally {
            request.disconnect();
        }
    }

    static Object result(HttpsURLConnection request) throws Exception {
        int status = request.getResponseCode();
        boolean ok = status >= 200 && status < 300;
        if (status >= 300 && status < 400) throw new IOException("Desktop redirects are blocked.");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = ok ? request.getInputStream() : request.getErrorStream()) {
            if (in == null) throw new IOException("The desktop returned HTTP " + status + ".");
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (bytes.size() + n > 32 * 1024 * 1024) throw new IOException("Desktop response too large.");
                bytes.write(buffer, 0, n);
            }
        }
        JSONObject response = new JSONObject(bytes.toString("UTF-8"));
        if (!ok || !response.optBoolean("ok")) {
            throw new IOException(response.optString("error", "Desktop request failed."));
        }
        return response.opt("value");
    }

    static HttpsURLConnection media(Peer peer, String key, String range) throws Exception {
        if (!key.matches("[a-f0-9]{64}")) throw new IOException("Missing media key.");
        HttpsURLConnection request = peer.open("/media/" + key, 60000);
        try {
            if (range != null && range.matches("bytes=[0-9]*-[0-9]*"))
                request.setRequestProperty("Range", range);
            int status = request.getResponseCode();
            if (status != 200 && status != 206) {
                result(request);
                throw new IOException("Unexpected media response.");
            }
            return request;
        } catch (Exception e) {
            request.disconnect();
            throw e;
        }
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        if (in == null || out == null) throw new IOException("Could not open the document.");
        byte[] buffer = new byte[128 * 1024];
        int n;
        while ((n = in.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Transfer cancelled.");
            out.write(buffer, 0, n);
        }
    }
}
