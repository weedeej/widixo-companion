package com.cutline.companion;

import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

public final class PeerTest {
    @Test public void acceptsLocalAndRoutedDesktopAuthorities() throws Exception {
        for (String address : new String[] {
                "127.0.0.1:49461", "192.168.1.10:49461", "100.64.21.8:49461", "203.0.113.44:443",
                "studio:49461", "studio-1.example.org:49461", "[2001:db8::1]:65535"
        }) assertNotNull(address, Peer.fresh(address));
    }

    @Test public void rejectsInvalidOrAmbiguousDestinations() {
        for (String address : new String[] {
                "example.org", "host:0", "host:65536", "host:090", "host:-1", "https://example.org:443",
                "a@host:443", "host:443/", "host/path:443", "host?q:443", "host#:443", "host :443",
                "-host:443", "a..b:443", "10.1:443", "192.168.01.1:443", "256.0.0.1:1",
                "::1:443", "[::1%25eth0]:49461", "[ab:::1]:443", "host\\path:443"
        }) assertThrows(address, IllegalArgumentException.class, () -> Peer.fresh(address));
    }
}
