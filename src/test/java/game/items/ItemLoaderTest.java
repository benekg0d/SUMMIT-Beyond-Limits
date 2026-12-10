package game.items;

import game.util.Diagnostic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ItemLoaderTest {
    private static ItemLoader.Result parse(String json, String owner) { return ItemLoader.parse(json, "test.json", owner); }

    @Test void validItemIsAccepted() {
        ItemLoader.Result r = parse("{\"schemaVersion\":1,\"id\":\"m:flask\",\"category\":\"survival\",\"weight\":0.3,\"maxStack\":1,"
                + "\"chargeType\":\"water\",\"maxCharge\":8,\"chargeWeightKg\":0.2,\"use\":\"drink\",\"color\":\"#336699\",\"icon\":\"m:textures/items/flask.png\"}", "m");
        assertTrue(r.ok(), r.errors.toString());
        assertEquals(ChargeType.WATER, r.def.chargeType);
        assertEquals(ItemType.Use.DRINK, r.def.use);
        assertEquals(0xFF336699, r.def.color);
        assertEquals("item.m.flask.name", r.def.nameKey);
    }

    @Test void rejectsBadIdsAndForeignNamespaces() {
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"flask\"}", "m").ok());                    // brak przestrzeni nazw
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"other:flask\"}", "m").ok());             // cudza przestrzen
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:../flask\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:A B\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1}", "m").ok());
    }

    @Test void rejectsBadNumbersAndEnums() {
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"weight\":-1}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"weight\":1e99}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"weight\":\"ciezki\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"maxStack\":0}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"category\":\"magia\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"equipmentSlot\":\"ogon\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"color\":\"red\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"actions\":[\"teleport\"]}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"properties\":{\"insulation\":1e30}}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"properties\":{\"insulation\":\"duzo\"}}", "m").ok());
    }

    @Test void rejectsInconsistentDefinitions() {
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"maxStack\":5,\"maxDurability\":10}", "m").ok());              // stos + wytrzymalosc
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"maxStack\":5,\"equipmentSlot\":\"axe\"}", "m").ok());          // stos + slot
        assertFalse(parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"chargeType\":\"fuel\",\"maxCharge\":0}", "m").ok());          // ladunek bez pojemnosci
    }

    @Test void schemaVersionIsEnforced() {
        assertFalse(parse("{\"id\":\"m:a\"}", "m").ok());
        assertFalse(parse("{\"schemaVersion\":99,\"id\":\"m:a\"}", "m").ok());
        assertTrue(parse("{\"schemaVersion\":1,\"id\":\"m:a\"}", "m").ok());
    }

    @Test void brokenJsonDoesNotThrow() {
        ItemLoader.Result r = parse("{ to nie jest json", "m");
        assertFalse(r.ok());
        assertFalse(r.errors.isEmpty());
    }

    @Test void unknownPropertiesAreWarnedAndIgnored() {
        ItemLoader.Result r = parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"properties\":{\"superSpeed\":9,\"insulation\":0.1}}", "m");
        assertTrue(r.ok());
        assertFalse(r.warnings.isEmpty());
        assertTrue(r.def.ignoredProps.contains("superSpeed"));
        assertEquals(0.1, r.def.props.get("insulation"), 1e-9);
    }

    // ---------------------------------------------------------------- 0.3.3: walidacja z poziomem, polem i przyczyna

    private static boolean has(ItemLoader.Result r, Diagnostic.Level level, String field) {
        for (Diagnostic d : r.issues) if (d.level == level && d.field.equals(field) && d.source.equals("test.json")) return true;
        return false;
    }

    private static String err(String json) {
        ItemLoader.Result r = parse(json, "m");
        assertFalse(r.ok(), json);
        return r.issues.toString();
    }

    @Test void validItemProducesNoIssues() {
        ItemLoader.Result r = parse("{\"schemaVersion\":1,\"id\":\"m:axe\",\"category\":\"climb\",\"weight\":0.6,\"maxStack\":1,\"maxDurability\":100,"
                + "\"equipmentSlot\":\"axe\",\"color\":\"#C8D0D8\",\"icon\":\"m:textures/items/axe.png\",\"model\":null,"
                + "\"actions\":[\"equip\",\"unequip\",\"drop\"],\"properties\":{\"iceAxe\":true,\"wear\":{\"climbing\":0.03}}}", "m");
        assertTrue(r.ok(), r.issues.toString());
        assertTrue(r.issues.isEmpty(), r.issues.toString());
    }

    @Test void brokenJsonReportsPosition() {
        ItemLoader.Result r = parse("{\n  \"schemaVersion\": 1,\n  \"id\": \"m:a\"\n  \"weight\": 1\n}", "m");
        assertFalse(r.ok());
        assertEquals(1, r.issues.size());
        Diagnostic d = r.issues.get(0);
        assertEquals(Diagnostic.Level.ERROR, d.level);
        assertEquals(Diagnostic.Category.ITEM_VALIDATION, d.category);
        assertTrue(d.reason.contains("linia 4"), d.reason);
    }

    @Test void missingRequiredFieldsNameTheField() {
        ItemLoader.Result noId = parse("{\"schemaVersion\":1,\"weight\":1}", "m");
        assertTrue(has(noId, Diagnostic.Level.ERROR, "id"), noId.issues.toString());
        ItemLoader.Result noSchema = parse("{\"id\":\"m:a\"}", "m");
        assertTrue(has(noSchema, Diagnostic.Level.ERROR, "schemaVersion"), noSchema.issues.toString());
        assertTrue(noSchema.issues.get(0).reason.contains("brak wymaganego pola"));
    }

    @Test void wrongTypesAreRejectedWithFieldName() {
        String[][] cases = {
                {"\"category\":5", "category"},
                {"\"name\":12", "name"},
                {"\"chargeType\":true", "chargeType"},
                {"\"use\":[\"eat\"]", "use"},
                {"\"color\":16711680", "color"},
                {"\"icon\":7", "icon"},
                {"\"actions\":\"drop\"", "actions"},
                {"\"properties\":[1,2]", "properties"},
                {"\"legacyNames\":\"OLD\"", "legacyNames"},
                {"\"maxStack\":2.5", "maxStack"},
                {"\"weight\":\"0.5\"", "weight"},
                {"\"id\":42", "id"},
        };
        for (String[] c : cases) {
            String json = c[1].equals("id") ? "{\"schemaVersion\":1," + c[0] + "}" : "{\"schemaVersion\":1,\"id\":\"m:a\"," + c[0] + "}";
            ItemLoader.Result r = parse(json, "m");
            assertFalse(r.ok(), json);
            assertTrue(has(r, Diagnostic.Level.ERROR, c[1]), json + " -> " + r.issues);
        }
    }

    @Test void unsupportedSchemaVersionsAreRejected() {
        assertTrue(err("{\"schemaVersion\":2,\"id\":\"m:a\"}").contains("nieobslugiwana wersja schematu 2"));
        assertTrue(err("{\"schemaVersion\":0,\"id\":\"m:a\"}").contains("schemaVersion"));
        assertTrue(err("{\"schemaVersion\":1.5,\"id\":\"m:a\"}").contains("liczby calkowitej"));
        assertTrue(err("{\"schemaVersion\":\"1\",\"id\":\"m:a\"}").contains("schemaVersion"));
        assertTrue(parse("{\"schemaVersion\":1.0,\"id\":\"m:a\"}", "m").ok());          // 1.0 == 1 w JSON
    }

    @Test void unsafeResourceReferencesAreRejected() {
        assertTrue(err("{\"schemaVersion\":1,\"id\":\"m:a\",\"icon\":\"m:../../config/settings.png\"}").contains("icon"));
        assertTrue(err("{\"schemaVersion\":1,\"id\":\"m:a\",\"icon\":\"m:/etc/x.png\"}").contains("icon"));
        assertTrue(err("{\"schemaVersion\":1,\"id\":\"m:a\",\"model\":\"m:a\\\\b\"}").contains("model"));
    }

    @Test void unknownFieldsAndQuestionableValuesAreOnlyWarnings() {
        ItemLoader.Result r = parse("{\"schemaVersion\":1,\"id\":\"m:a-b\",\"colour\":\"#FFFFFF\",\"icon\":\"m:textures/a.jpg\",\"model\":\"m:models/a.obj\","
                + "\"actions\":[\"drop\",\"drop\",\"equip\"],\"legacyNames\":[\"A_B\"]}", "m");
        assertTrue(r.ok(), r.issues.toString());
        assertTrue(has(r, Diagnostic.Level.WARNING, "colour"));
        assertTrue(has(r, Diagnostic.Level.WARNING, "id"));            // '-' poza [a-z0-9_] z docs/ITEM_FORMAT.md
        assertTrue(has(r, Diagnostic.Level.WARNING, "icon"));          // nie .png
        assertTrue(has(r, Diagnostic.Level.WARNING, "model"));         // zarezerwowane
        assertTrue(has(r, Diagnostic.Level.WARNING, "actions"));       // powtorzona + equip bez slotu
        assertTrue(has(r, Diagnostic.Level.WARNING, "legacyNames"));   // tylko summit:
        assertEquals(2, r.def.actions.size());
    }

    @Test void stringViewsStayCompatibleWithIssues() {
        ItemLoader.Result r = parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"weight\":-1,\"properties\":{\"x\":1}}", "m");
        assertEquals(Diagnostic.count(r.issues, Diagnostic.Level.ERROR), r.errors.size());
        assertEquals(Diagnostic.count(r.issues, Diagnostic.Level.WARNING), r.warnings.size());
        assertTrue(r.errors.get(0).startsWith("test.json: weight: "), r.errors.get(0));
    }

    @Test void nestedPropertiesAreFlattened() {
        ItemLoader.Result r = parse("{\"schemaVersion\":1,\"id\":\"m:a\",\"properties\":{\"wear\":{\"moving\":0.5},\"harness\":true}}", "m");
        assertEquals(0.5, r.def.props.get("wear.moving"), 1e-9);
        assertEquals(1.0, r.def.props.get("harness"), 1e-9);
        assertTrue(r.def.ignoredProps.isEmpty());
    }
}
