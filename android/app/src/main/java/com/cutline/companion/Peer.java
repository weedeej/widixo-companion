package com.cutline.companion;

import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** A single desktop identity. Its TLS policy never changes global HTTPS defaults. */
final class Peer {
    private static final Pattern ADDRESS = Pattern.compile(
            "([A-Za-z0-9.-]{1,253}|\\[[0-9A-Fa-f:.]+\\]):([1-9][0-9]{0,4})");
    final String address;
    final String token;
    private final CertificatePin pin;
    private final SSLSocketFactory sockets;

    static Peer fresh(String address) throws GeneralSecurityException {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return new Peer(address, hex(secret), null);
    }

    Peer(String address, String token, String savedPin) throws GeneralSecurityException {
        if (!validAddress(address)) throw new IllegalArgumentException("Enter a desktop hostname or IP address and port.");
        if (!token.matches("[0-9a-f]{64}") || (savedPin != null && !savedPin.matches("[0-9a-f]{64}")))
            throw new IllegalArgumentException("Invalid saved pairing. Connect again.");
        this.address = address;
        this.token = token;
        pin = new CertificatePin(savedPin);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{pin}, null);
        sockets = context.getSocketFactory();
    }

    // Only an authority, never a URL or userinfo. DNS names and routed IPs
    // still authenticate with the exact desktop certificate and pairing code.
    static boolean validAddress(String address) {
        Matcher match = ADDRESS.matcher(address);
        if (!match.matches() || Integer.parseInt(match.group(2)) > 65535) return false;
        String host = match.group(1);
        if (host.matches("[0-9.]+")) {
            String[] parts = host.split("\\.", -1);
            if (parts.length != 4) return false;
            for (String part : parts) {
                if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) return false;
            }
        } else if (!host.startsWith("[")) {
            for (String label : host.split("\\.", -1)) {
                if (!label.matches("[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")) return false;
            }
        }
        try {
            return new URI("https://" + address).parseServerAuthority().getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    String fingerprint() {
        return pin.sha256;
    }

    static final class ProfileChanged extends CertificateException {
        final String fingerprint;

        ProfileChanged(String fingerprint) {
            super("Desktop certificate changed. Pair again.");
            this.fingerprint = fingerprint;
        }
    }

    static String changedFingerprint(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ProfileChanged changed) return changed.fingerprint;
        }
        return null;
    }

    String pairingCode() throws GeneralSecurityException {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        hash.update(pin.leaf);
        hash.update(token.getBytes(StandardCharsets.US_ASCII));
        return hex(hash.digest()).substring(0, 10).toUpperCase(Locale.ROOT);
    }

    HttpsURLConnection open(String path, int readTimeout) throws IOException {
        if (pin.sha256 == null && !path.equals("/pair")) throw new IOException("Pair with Widixo first.");
        HttpsURLConnection connection = (HttpsURLConnection)
                new URL("https://" + address + path).openConnection(Proxy.NO_PROXY);
        connection.setSSLSocketFactory(sockets);
        // The desktop has a self-signed certificate. Its exact DER identity, verified
        // by the user on both screens, replaces CA and DNS-based authentication.
        connection.setHostnameVerifier((host, session) -> {
            try {
                return pin.matches((X509Certificate) session.getPeerCertificates()[0]);
            } catch (SSLPeerUnverifiedException | GeneralSecurityException e) {
                return false;
            }
        });
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(6500);
        connection.setReadTimeout(readTimeout);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept-Encoding", "identity");
        return connection;
    }

    static String hex(byte[] bytes) {
        StringBuilder encoded = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            encoded.append(Character.forDigit((b >> 4) & 15, 16));
            encoded.append(Character.forDigit(b & 15, 16));
        }
        return encoded.toString();
    }

    private static final class CertificatePin implements X509TrustManager {
        private volatile String sha256;
        private byte[] leaf;

        CertificatePin(String saved) {
            sha256 = saved;
        }

        boolean matches(X509Certificate certificate) throws GeneralSecurityException {
            return hex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded())).equals(sha256);
        }

        @Override public synchronized void checkServerTrusted(X509Certificate[] chain, String auth)
                throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("Missing certificate.");
            chain[0].checkValidity();
            try {
                if (sha256 == null) {
                    // Only /pair can initiate this handshake. Capture once, before HTTP sends a body.
                    leaf = chain[0].getEncoded();
                    sha256 = hex(MessageDigest.getInstance("SHA-256").digest(leaf));
                } else {
                    String presented = hex(MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded()));
                    if (!presented.equals(sha256)) throw new ProfileChanged(presented);
                }
            } catch (ProfileChanged changed) {
                throw changed;
            } catch (GeneralSecurityException e) {
                throw new CertificateException(e.getMessage(), e);
            }
        }

        @Override public void checkClientTrusted(X509Certificate[] chain, String auth)
                throws CertificateException {
            throw new CertificateException("Only desktop certificates are accepted.");
        }

        @Override public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
