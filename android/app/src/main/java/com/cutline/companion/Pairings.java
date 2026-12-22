package com.cutline.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One desktop address can present a different pinned identity for each local profile. */
final class Pairings {
    private final List<Peer> profiles = new ArrayList<>();

    Pairings(JSONObject saved) throws Exception {
        JSONArray entries = saved.optJSONArray("profiles");
        if (entries == null) {
            // Earlier versions sealed just the most recent connection.
            if (saved.has("address")) remember(decode(saved));
        } else {
            for (int i = 0; i < entries.length(); i++) remember(decode(entries.getJSONObject(i)));
        }
    }

    private static Peer decode(JSONObject item) throws Exception {
        return new Peer(item.getString("address"), item.getString("token"), item.getString("fingerprint"));
    }

    Peer latest() {
        return profiles.isEmpty() ? null : profiles.get(profiles.size() - 1);
    }

    Peer match(String address, String fingerprint) {
        for (Peer peer : profiles) {
            if (peer.address.equals(address) && peer.fingerprint().equals(fingerprint)) return peer;
        }
        return null;
    }

    void remember(Peer peer) {
        if (latest() != null && !latest().address.equals(peer.address)) profiles.clear();
        profiles.remove(match(peer.address, peer.fingerprint()));
        profiles.add(peer);
    }

    void forget(Peer peer) {
        Peer old = match(peer.address, peer.fingerprint());
        if (old != null && old.token.equals(peer.token)) profiles.remove(old);
    }

    JSONObject json() throws Exception {
        JSONArray entries = new JSONArray();
        for (Peer peer : profiles) {
            entries.put(new JSONObject().put("address", peer.address)
                    .put("token", peer.token).put("fingerprint", peer.fingerprint()));
        }
        return new JSONObject().put("profiles", entries);
    }
}
