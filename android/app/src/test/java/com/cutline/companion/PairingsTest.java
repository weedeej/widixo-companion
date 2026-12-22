package com.cutline.companion;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public final class PairingsTest {
    private final String address = "studio:49461";
    private final String guestPin = "a".repeat(64);
    private final String signedPin = "b".repeat(64);

    @Test public void guestAndAccountResumeOnlyWithTheirOwnCertificate() throws Exception {
        JSONObject legacy = new JSONObject().put("address", address)
                .put("token", "1".repeat(64)).put("fingerprint", guestPin);
        Pairings profiles = new Pairings(legacy);
        assertEquals(guestPin, profiles.latest().fingerprint());
        assertNull(profiles.match(address, signedPin));
        profiles.remember(new Peer(address, "2".repeat(64), signedPin));
        profiles = new Pairings(new JSONObject(profiles.json().toString()));
        assertEquals(signedPin, profiles.latest().fingerprint());
        assertEquals("1".repeat(64), profiles.match(address, guestPin).token);
        assertEquals("2".repeat(64), profiles.match(address, signedPin).token);
        assertNull(profiles.match("other:49461", signedPin));
        assertNull(profiles.match(address, "c".repeat(64)));
        profiles.forget(profiles.latest());
        assertNull(profiles.match(address, signedPin));
        assertEquals(guestPin, profiles.latest().fingerprint());
    }

    @Test public void reapprovalReplacesOnlyTheMatchingTokenAndChangingAddressStartsFresh() throws Exception {
        Pairings profiles = new Pairings(new JSONObject());
        profiles.remember(new Peer(address, "1".repeat(64), guestPin));
        profiles.remember(new Peer(address, "2".repeat(64), signedPin));
        profiles.remember(new Peer(address, "3".repeat(64), guestPin));
        assertEquals("3".repeat(64), profiles.match(address, guestPin).token);
        assertEquals("2".repeat(64), profiles.match(address, signedPin).token);
        profiles.remember(new Peer("other:49461", "4".repeat(64), signedPin));
        assertNull(profiles.match(address, guestPin));
        assertNull(profiles.match(address, signedPin));
    }
}
