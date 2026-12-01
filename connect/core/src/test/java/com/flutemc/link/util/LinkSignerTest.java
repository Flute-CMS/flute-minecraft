package com.flutemc.link.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Pinned against the site: PROTOCOL.md §1.2 test vector (LinkSignatureTest.php). */
class LinkSignerTest {

    private static final String TOKEN = "flute_srv_000000000000000000000000000000000000000000000000";

    private static final String NONCE = "0123456789abcdef0123456789abcdef";

    @Test
    void matchesTheProtocolTestVector() {
        assertEquals("cbe3cc46f0b79ea16de4264ea3ab137794211a5c110fe019f61da62e1bc91e6c",
                LinkSigner.sha256Hex(TOKEN.getBytes(StandardCharsets.UTF_8)));
        assertEquals("sha256=509dbb33cb45c3632c295cbc3d9aed2784d5184729aa4210a11be4aa8aa88a29", LinkSigner.sign(
                TOKEN, "1790000000000", "POST", "/api/v1/link/sync", "{}".getBytes(StandardCharsets.UTF_8), NONCE));
    }

    @Test
    void keyIdMatchesTheProtocolTestVector() {
        assertEquals("198d655d2b718c74ee009a316dccfb17", LinkSigner.keyId(TOKEN));
    }

    @Test
    void answerSignatureMatchesTheProtocolTestVector() {
        String nonce = "0123456789abcdef0123456789abcdef";
        String signed = "{\"ok\":true,\"data\":{}}";
        String signature = "sha256=62e84f9e7f19ab2ae80abdd78c0f2841f5f5571eedec5f5091028e4b16a20edd";
        assertEquals("4abf9b7abadb46bb07b55d2551254999420515d76e9d5f6542407e892f731d60",
                LinkSigner.sha256Hex(signed.getBytes(StandardCharsets.UTF_8)));
        assertEquals(signature, LinkSigner.answerSignature(TOKEN, nonce, 200, signed));
        assertTrue(LinkSigner.answerIsSigned(TOKEN, nonce, 200, signed, signature));
        assertFalse(LinkSigner.answerIsSigned(TOKEN, nonce, 500, signed, signature), "another status");
        assertFalse(LinkSigner.answerIsSigned(TOKEN, nonce.replace('0', '1'), 200, signed, signature), "another nonce");
        assertFalse(LinkSigner.answerIsSigned(TOKEN, nonce, 200, signed + " ", signature), "another body");
        assertFalse(LinkSigner.answerIsSigned(TOKEN, nonce, 200, signed, null));
        assertTrue(LinkSigner.nonce().matches("[0-9a-f]{32}"));
        assertNotEquals(LinkSigner.nonce(), LinkSigner.nonce());
    }

    @Test
    void methodIsUpperCasedAndEverySignedPartMatters() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String base = LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync", body, NONCE);
        assertEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "post", "/api/v1/link/sync", body, NONCE));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000001", "POST", "/api/v1/link/sync", body, NONCE));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync?x=1", body, NONCE));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync", new byte[0], NONCE));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync", body, NONCE.replace('0', '1')));
    }

    @Test
    void timestampsStrictlyIncrease() {
        long prev = Long.parseLong(LinkSigner.nextTimestamp());
        for (int i = 0; i < 1000; i++) {
            long next = Long.parseLong(LinkSigner.nextTimestamp());
            assertTrue(next > prev);
            prev = next;
        }
    }
}
