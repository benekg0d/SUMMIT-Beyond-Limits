package game.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class JsonTest {
    @Test void parsesBasicDocument() {
        Map<String, Object> m = Json.parseObject("{\"a\": 1.5, \"b\": [true, false, null, \"x\\u0105\"], \"c\": {\"d\": -2e2}}");
        assertEquals(1.5, (Double) m.get("a"), 1e-9);
        assertEquals("xą", ((List<?>) m.get("b")).get(3));
        assertEquals(-200.0, (Double) ((Map<?, ?>) m.get("c")).get("d"), 1e-9);
    }

    @Test void roundTripKeepsOrderAndValues() {
        Map<String, Object> o = Json.obj("z", 1, "a", "tekst \"z cudzysłowem\"\n", "l", java.util.Arrays.asList(1, 2, 3), "n", null);
        String text = Json.write(o);
        Map<String, Object> back = Json.parseObject(text);
        assertEquals("[z, a, l, n]", back.keySet().toString());
        assertEquals("tekst \"z cudzysłowem\"\n", back.get("a"));
        assertNull(back.get("n"));
    }

    @Test void rejectsBrokenDocuments() {
        String[] bad = {"", "{", "{\"a\":}", "{\"a\":1,}", "[1,2", "{\"a\":1} x", "{'a':1}", "{\"a\":01}", "{\"a\":1,\"a\":2}", "\"niezamkniety", "{\"a\":\"\\q\"}", "nul"};
        for (String b : bad) assertThrows(Json.JsonException.class, () -> Json.parse(b));
    }

    @Test void limitsDepthAndSize() {
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < Json.MAX_DEPTH + 5; i++) deep.append('[');
        assertThrows(Json.JsonException.class, () -> Json.parse(deep.toString()));
        char[] big = new char[Json.MAX_CHARS + 1];
        java.util.Arrays.fill(big, ' ');
        assertThrows(Json.JsonException.class, () -> Json.parse(new String(big)));
    }

    @Test void refusesToWriteNaNAndInfinity() {
        assertThrows(Json.JsonException.class, () -> Json.write(Json.obj("x", Double.NaN)));
        assertThrows(Json.JsonException.class, () -> Json.write(Json.obj("x", Float.POSITIVE_INFINITY)));
    }

    @Test void objAccessorsFallBackToDefaults() {
        Json.Obj o = new Json.Obj(Json.parseObject("{\"s\":\"t\",\"n\":3,\"b\":true}"));
        assertEquals("t", o.str("s", "d"));
        assertEquals("d", o.str("n", "d"));
        assertEquals(7, o.integer("zle", 7));
        assertTrue(o.bool("b", false));
        assertFalse(o.has("brak"));
    }

    @Test void largeLongsSurviveAsStrings() {
        long seed = 9_007_199_254_740_993L;      // > 2^53: jako liczba JSON traci precyzje, dlatego zapis uzywa napisu
        Map<String, Object> m = Json.parseObject(Json.write(Json.obj("seed", String.valueOf(seed))));
        assertEquals(seed, Long.parseLong((String) m.get("seed")));
    }

    // ---------------------------------------------------------------- 0.3.3

    @Test void errorsReportLineAndColumn() {
        Json.JsonException e = assertThrows(Json.JsonException.class, () -> Json.parse("{\n  \"a\": 1,\n  \"b\": tru\n}"));
        assertTrue(e.getMessage().contains("linia 3"), e.getMessage());
        Json.JsonException dup = assertThrows(Json.JsonException.class, () -> Json.parse("{\"id\":1,\"id\":2}"));
        assertTrue(dup.getMessage().contains("\"id\""), dup.getMessage());
    }

    @Test void rejectsNaNInfinityAndHugeNumbers() {
        for (String b : new String[]{"{\"a\":NaN}", "{\"a\":Infinity}", "{\"a\":-Infinity}", "{\"a\":1e400}", "{\"a\":.5}", "{\"a\":+1}"})
            assertThrows(Json.JsonException.class, () -> Json.parse(b), b);
    }

    @Test void typeNamesAndIntegerChecks() {
        Map<String, Object> m = Json.parseObject("{\"o\":{},\"l\":[],\"s\":\"x\",\"n\":1.5,\"i\":3,\"f\":3.0,\"b\":false,\"z\":null,\"big\":1e12}");
        assertEquals("obiekt", Json.typeName(m.get("o")));
        assertEquals("tablica", Json.typeName(m.get("l")));
        assertEquals("tekst", Json.typeName(m.get("s")));
        assertEquals("liczba", Json.typeName(m.get("n")));
        assertEquals("boolean", Json.typeName(m.get("b")));
        assertEquals("null", Json.typeName(m.get("z")));
        assertTrue(Json.isInt(m.get("i")));
        assertTrue(Json.isInt(m.get("f")));
        assertFalse(Json.isInt(m.get("n")));
        assertFalse(Json.isInt(m.get("big")));        // poza zakresem int
        assertFalse(Json.isInt(m.get("s")));
        assertEquals("3", Json.text(m.get("i")));
        assertEquals("1.5", Json.text(m.get("n")));
        assertEquals("\"x\"", Json.text(m.get("s")));
    }

    @Test void diagnosticFormats() {
        Diagnostic d = Diagnostic.error(Diagnostic.Category.ITEM_VALIDATION, "mods/example/items/example.json", "weight", "wartosc poza zakresem");
        assertEquals("[ERROR] [ITEM_VALIDATION] mods/example/items/example.json: weight: wartosc poza zakresem", d.toString());
        assertEquals("[ERROR] [ITEM_VALIDATION]\nSource: mods/example/items/example.json\nField: weight\nReason: wartosc poza zakresem\n", d.toBlock());
        Map<String, Object> back = Json.parseObject(Json.write(d.toJson()));
        assertEquals("ERROR", back.get("level"));
        assertEquals("weight", back.get("field"));
        assertEquals("plik: blad", Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, "plik", "", "blad").message());
    }
}
