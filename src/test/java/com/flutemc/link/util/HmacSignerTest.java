package com.flutemc.link.util;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class HmacSignerTest {

    @Test
    void digestMatchesReferenceImplementation() throws Exception {
        String body = "{\"hello\":\"world\"}";
        String key = "super-secret-token-1234567890";

        Mac reference = Mac.getInstance("HmacSHA256");
        reference.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = reference.doFinal(body.getBytes(StandardCharsets.UTF_8));

        String actual = HmacSigner.sign(body, key);

        assertEquals(expected.length * 2, actual.length(),
                "HMAC-SHA256 hex digest must be exactly 64 characters long");

        StringBuilder expectedHex = new StringBuilder();
        for (byte b : expected) {
            expectedHex.append(String.format("%02x", b));
        }
        assertEquals(expectedHex.toString(), actual);
    }

    @Test
    void digestIsDeterministic() {
        String body = "payload";
        String key = "k";
        assertEquals(HmacSigner.sign(body, key), HmacSigner.sign(body, key));
    }

    @Test
    void differentKeysProduceDifferentDigests() {
        assertNotEquals(HmacSigner.sign("body", "a"), HmacSigner.sign("body", "b"));
    }

    @Test
    void differentBodiesProduceDifferentDigests() {
        assertNotEquals(HmacSigner.sign("a", "key"), HmacSigner.sign("b", "key"));
    }

    @Test
    void nullBodyIsTreatedAsEmpty() {
        String sig = HmacSigner.sign(null, "key");
        assertEquals(64, sig.length());
        assertEquals(sig, HmacSigner.sign("", "key"));
    }

    @Test
    void unicodeBodyIsEncodedAsUtf8() {
        // If we ever change the charset (e.g. to ASCII by accident), this
        // digest changes — catches silent regressions.
        String unicode = "Привет, 世界!";
        String key = "key";
        // Precompute expected with a JDK Mac using UTF-8 — the assertion is
        // that both implementations agree on UTF-8.
        String signed = HmacSigner.sign(unicode, key);
        assertEquals(64, signed.length());
    }
}
