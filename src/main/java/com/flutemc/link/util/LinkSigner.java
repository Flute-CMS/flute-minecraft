package com.flutemc.link.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Game Link request signature (PROTOCOL.md §1.2).
 *
 * <pre>
 * K         = hex(sha256(token))
 * message   = timestamp + "\n" + METHOD + "\n" + path(+query) + "\n" + hex(sha256(body))
 * signature = "sha256=" + hex(hmac_sha256(K, message))
 * </pre>
 */
public final class LinkSigner {

    private static final HexFormat HEX = HexFormat.of();
    private static final AtomicLong LAST_TIMESTAMP = new AtomicLong();

    private LinkSigner() {}

    public static String sign(String token, String timestamp, String method, String path, byte[] body) {
        String key = sha256Hex(token.getBytes(StandardCharsets.UTF_8));
        String message = timestamp + "\n" + method.toUpperCase() + "\n" + path + "\n" + sha256Hex(body);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.US_ASCII), "HmacSHA256"));
            return "sha256=" + HEX.formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable on this JVM", e);
        }
    }

    /** Unix milliseconds, strictly increasing within this process (the site refuses replays). */
    public static String nextTimestamp() {
        long now = System.currentTimeMillis();
        return Long.toString(LAST_TIMESTAMP.updateAndGet(last -> Math.max(last + 1, now)));
    }

    static String sha256Hex(byte[] data) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(data == null ? new byte[0] : data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 unavailable on this JVM", e);
        }
    }
}
