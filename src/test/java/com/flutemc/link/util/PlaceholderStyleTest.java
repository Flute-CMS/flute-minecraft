package com.flutemc.link.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaceholderStyleTest {

    @Test
    void curlyStyleWrapsWithBraces() {
        assertEquals("{player}", PlaceholderStyle.CURLY.token("player"));
    }

    @Test
    void percentStyleWrapsWithPercents() {
        assertEquals("%player%", PlaceholderStyle.PERCENT.token("player"));
    }

    @Test
    void parseAcceptsAliases() {
        assertEquals(PlaceholderStyle.CURLY, PlaceholderStyle.parse("curly", PlaceholderStyle.PERCENT));
        assertEquals(PlaceholderStyle.CURLY, PlaceholderStyle.parse("{}", PlaceholderStyle.PERCENT));
        assertEquals(PlaceholderStyle.PERCENT, PlaceholderStyle.parse("percent", PlaceholderStyle.CURLY));
        assertEquals(PlaceholderStyle.PERCENT, PlaceholderStyle.parse("papi", PlaceholderStyle.CURLY));
    }

    @Test
    void parseFallsBackForUnknownInput() {
        assertEquals(PlaceholderStyle.CURLY,
                PlaceholderStyle.parse(null, PlaceholderStyle.CURLY));
        assertEquals(PlaceholderStyle.PERCENT,
                PlaceholderStyle.parse("garbage", PlaceholderStyle.PERCENT));
    }
}
