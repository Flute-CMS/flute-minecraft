package com.flutemc.link.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;

/**
 * GameLink request signature (PROTOCOL.md §1.2).
 *
 * <pre>
 * K         = hex(sha256(token))
 * message   = timestamp + "\n" + METHOD + "\n" + path(+query) + "\n" + hex(sha256(body)) + "\n" + nonce
 * signature = "sha256=" + hex(hmac_sha256(K, message))
 * </pre>
 */
public final class LinkSigner {

    private static final HexFormat HEX = HexFormat.of();
    private static final AtomicLong LAST_TIMESTAMP = new AtomicLong();
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    private LinkSigner() {}

    /** The nonce is signed too, so it cannot be swapped on the way. */
    public static String sign(String token, String timestamp, String method, String path, byte[] body, String nonce) {
        return hmac(token, timestamp + "\n" + method.toUpperCase() + "\n" + path + "\n" + sha256Hex(body) + "\n" + nonce);
    }

    /** Does {@code signature} prove the site wrote {@code signed} as the answer to the request carrying {@code nonce}? */
    public static boolean answerIsSigned(String token, String nonce, int status, String signed, String signature) {
        String expected = answerSignature(token, nonce, status, signed);
        return signature != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII), signature.getBytes(StandardCharsets.UTF_8));
    }

    public static String answerSignature(String token, String nonce, int status, String signed) {
        return hmac(token, "response\n" + nonce + "\n" + status + "\n" + sha256Hex(signed.getBytes(StandardCharsets.UTF_8)));
    }

    /** Names the server in a token-less request (§1.2a): one-way, so neither K nor the token can be read from it. */
    public static String keyId(String token) {
        return sha256Hex(sha256Hex(token.getBytes(StandardCharsets.UTF_8)).getBytes(StandardCharsets.US_ASCII)).substring(0, 32);
    }

    public static String nonce() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HEX.formatHex(bytes);
    }

    private static String hmac(String token, String message) {
        String key = sha256Hex(token.getBytes(StandardCharsets.UTF_8));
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
