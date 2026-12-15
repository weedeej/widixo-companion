package com.cutline.companion;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import static org.junit.Assert.*;

public class MediaStreamTest {
    // A TLS stream may have very little of the response in its receive buffer.
    private ByteArrayInputStream response() {
        return new ByteArrayInputStream(new byte[] { 10, 11, 12, 13 }) {
            @Override public int available() { return 1; }
        };
    }

    @Test public void webViewMaySeekToAnOffsetBeyondTheReceiveBuffer() throws IOException {
        try (MediaStream stream = new MediaStream(response(), 4, "bytes 1200000-1200003/15323848")) {
            assertEquals(15323848, stream.available());
            assertEquals(1200000, stream.skip(1200000));
            assertEquals(4, stream.available());
            byte[] data = new byte[4];
            assertEquals(4, stream.read(data));
            assertArrayEquals(new byte[] { 10, 11, 12, 13 }, data);
            assertEquals(-1, stream.read());
        }
    }

    @Test public void ordinaryResourcesAndReadsWithoutAnInitialSkip() throws IOException {
        try (MediaStream stream = new MediaStream(response(), 4, null)) {
            assertEquals(4, stream.available());
            assertEquals(2, stream.skip(2));
            assertEquals(12, stream.read());
            assertEquals(1, stream.available());
        }
        try (MediaStream stream = new MediaStream(response(), 4, "bytes 10-13/14")) {
            assertEquals(10, stream.read());
            assertEquals(2, stream.skip(2));
            assertEquals(13, stream.read());
        }
    }

    @Test public void invalidHostRangeIsRejected() {
        assertThrows(IOException.class, () -> new MediaStream(response(), 4, "bytes 10-14/20"));
        assertThrows(IOException.class, () -> new MediaStream(response(), 4, "bytes 10-13/13"));
    }

    @Test public void largeSourceDoesNotOverflowTheOffset() throws IOException {
        try (MediaStream stream = new MediaStream(response(), 4, "bytes 3500000000-3500000003/4000000000")) {
            assertEquals(0, stream.available());
            assertEquals(3500000000L, stream.skip(3500000000L));
            assertEquals(10, stream.read());
        }
    }
}
