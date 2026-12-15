package com.cutline.companion;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapts an already ranged host response to WebView's full-resource seek protocol. */
final class MediaStream extends FilterInputStream {
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
    private final long total;
    private long prefix;
    private long remaining;
    private boolean positioned;

    MediaStream(InputStream body, long length, String range) throws IOException {
        super(body);
        if (length < 0) throw new IOException("Missing media length.");
        remaining = length;
        if (range == null) {
            total = length;
        } else {
            Matcher m = RANGE.matcher(range);
            if (!m.matches()) throw new IOException("Invalid media range.");
            prefix = Long.parseLong(m.group(1));
            long end = Long.parseLong(m.group(2));
            total = Long.parseLong(m.group(3));
            if (prefix > end || end >= total || end - prefix + 1 != length)
                throw new IOException("Inconsistent media range.");
        }
    }

    @Override public int available() {
        // Before the first read WebView uses this to check the requested range
        // and set Content-Length. TLS available() only counts buffered bytes.
        long size = positioned ? remaining : total;
        return size > Integer.MAX_VALUE ? 0 : (int) size;
    }

    @Override public long skip(long n) throws IOException {
        if (n <= 0) return 0;
        // The host already skipped to the first byte. Acknowledge WebView's
        // initial seek without discarding those bytes a second time.
        long covered = Math.min(n, prefix);
        prefix -= covered;
        positioned = prefix == 0;
        if (covered == n) return covered;
        long skipped = super.skip(Math.min(remaining, n - covered));
        remaining -= skipped;
        return covered + skipped;
    }

    @Override public int read(byte[] buffer, int offset, int count) throws IOException {
        positioned = true;
        prefix = 0;
        int n = super.read(buffer, offset, count);
        if (n > 0) remaining -= n;
        return n;
    }

    @Override public int read() throws IOException {
        positioned = true;
        prefix = 0;
        int b = super.read();
        if (b >= 0) remaining--;
        return b;
    }
}
