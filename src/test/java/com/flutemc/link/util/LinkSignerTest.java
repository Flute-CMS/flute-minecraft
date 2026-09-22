package com.flutemc.link.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Pinned against the site: PROTOCOL.md §1.2 test vector (LinkSignatureTest.php). */
class LinkSignerTest {

    private static final String TOKEN = "flute_srv_000000000000000000000000000000000000000000000000";

    @Test
    void matchesTheProtocolTestVector() {
        assertEquals("cbe3cc46f0b79ea16de4264ea3ab137794211a5c110fe019f61da62e1bc91e6c",
                LinkSigner.sha256Hex(TOKEN.getBytes(StandardCharsets.UTF_8)));
        assertEquals("44136fa355b3678a1146ad16f7e8649e94fb4fc21fe77e8310c060f61caaff8a",
                LinkSigner.sha256Hex("{}".getBytes(StandardCharsets.UTF_8)));
        assertEquals("sha256=51b684174529a76735186c9f2ce1f21dd5975cd2223f64b89a1ad903155611eb",
                LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync", "{}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void methodIsUpperCasedAndEverySignedPartMatters() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String base = LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync", body);
        assertEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "post", "/api/v1/link/sync", body));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000001", "POST", "/api/v1/link/sync", body));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync?x=1", body));
        assertNotEquals(base, LinkSigner.sign(TOKEN, "1790000000000", "POST", "/api/v1/link/sync", new byte[0]));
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
