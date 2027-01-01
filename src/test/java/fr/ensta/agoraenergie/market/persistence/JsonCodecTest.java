package fr.ensta.agoraenergie.market.persistence;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class JsonCodecTest {

    private static Map<String, Object> sample() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("texte", "é \"cité\" \\ / \n\r\t\b\f \u0001 \u2028 ligne");
        map.put("nombre", new BigDecimal("-12.50"));
        map.put("vrai", true);
        map.put("faux", false);
        map.put("nul", null);
        map.put("liste", Arrays.<Object>asList("a", new BigDecimal("1"), Collections.emptyList()));
        map.put("objet", Collections.emptyMap());
        return map;
    }

    @Test
    public void roundTripsCompactOnOneLine() {
        String json = JsonCodec.write(sample());
        assertFalse(json.contains("\n"));
        assertEquals(sample(), JsonCodec.parseObject(json));
    }

    @Test
    public void roundTripsPretty() {
        assertEquals(sample(), JsonCodec.parseObject(JsonCodec.writePretty(sample())));
    }

    @Test
    public void readsEscapesAndNumbers() {
        assertEquals("/é", JsonCodec.parse(" \"\\/\\u00e9\" "));
        assertEquals(new BigDecimal("1.5E+3"), JsonCodec.parse("1.5e3"));
        assertEquals("7", JsonCodec.write(7));
        assertEquals("\"SELL\"", JsonCodec.write(fr.ensta.agoraenergie.market.model.OfferType.SELL));
    }

    @Test
    public void rejectsInvalidJson() {
        String[] invalid = {"", "{", "{\"a\"", "{\"a\":1", "{a:1}", "{\"a\":1,}", "[1", "[1 2]", "\"abc", "\"\\", "\"\\x\"",
                "\"\\u12\"", "\"\\uzzzz\"", "\"a\nb\"", "tru", "nul", "1-2", "@", "{} {}"};
        for (String json : invalid) {
            assertThrows(IllegalArgumentException.class, () -> JsonCodec.parse(json), json);
        }
        assertThrows(IllegalArgumentException.class, () -> JsonCodec.parse(null));
        assertThrows(IllegalArgumentException.class, () -> JsonCodec.parseObject("[]"));
    }
}
