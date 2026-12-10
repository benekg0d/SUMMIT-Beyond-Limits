package game.items;

import game.util.Diagnostic;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class ItemRegistryTest {
    private static final String[] LEGACY = {"HELMET", "GOGGLES", "LIGHT_JACKET", "DOWN_JACKET", "GLOVES", "BOOTS", "PACK_SMALL", "PACK_LARGE", "HARNESS",
            "CRAMPONS", "ICE_AXE", "ROPE", "ICE_SCREW", "OXYGEN_BOTTLE", "O2_MASK", "FUEL", "WATER_BOTTLE", "TENT", "STOVE", "FIRST_AID",
            "DEXAMETHASONE", "DIAMOX", "ENERGY_BAR", "CHOCOLATE", "DRIED_MEAL"};

    @Test void allBaseItemsAreLoadedFromJson() {
        assertEquals(25, ItemRegistry.all().size());
        for (ItemType t : ItemRegistry.all()) {
            assertTrue(t.isDefined());
            assertEquals("summit", t.id.namespace);
        }
    }

    @Test void legacyEnumNamesMapToNamespacedIds() {
        assertSame(ItemType.ICE_AXE, ItemRegistry.byName("ICE_AXE"));
        assertEquals("summit:ice_axe", ItemRegistry.byName("ICE_AXE").id.toString());
        assertEquals("summit:down_jacket", ItemRegistry.byName("DOWN_JACKET").id.toString());
        assertEquals("summit:energy_bar", ItemRegistry.byName("ENERGY_BAR").id.toString());
        for (String l : LEGACY) assertNotNull(ItemRegistry.byName(l), l);
        assertNull(ItemRegistry.byName("NIE_ISTNIEJE"));
    }

    @Test void indexListsEveryItemFile() throws Exception {
        try (InputStream in = ItemRegistryTest.class.getResourceAsStream("/data/summit/items/index.json")) {
            Set<String> names = new HashSet<>();
            for (Object o : new game.util.Json.Obj(game.util.Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8))).list("items")) names.add((String) o);
            assertEquals(25, names.size());
            for (String n : names) assertNotNull(ItemRegistryTest.class.getResource("/data/summit/items/" + n + ".json"), n);
        }
    }

    @Test void baseItemsKeepVersion031Balance() {
        assertEquals(35f, ItemType.PACK_LARGE.packCapacity(), 0f);
        assertEquals(20f, ItemType.PACK_SMALL.packCapacity(), 0f);
        assertEquals(60f, ItemType.ROPE.maxCharge, 0f);
        assertEquals(10, ItemType.ICE_SCREW.stackMax);
        assertEquals(5f, ItemType.WATER_BOTTLE.maxCharge, 0f);
        assertEquals(ChargeType.OXYGEN, ItemType.OXYGEN_BOTTLE.chargeType);
        assertEquals(0.60, ItemType.DOWN_JACKET.prop("insulation", 0), 1e-9);
        assertEquals(0.30, ItemType.LIGHT_JACKET.prop("insulation", 0), 1e-9);
        assertEquals(0.85, ItemType.HELMET.prop("impactMultiplier", 1), 1e-9);
        assertEquals(450, ItemType.ENERGY_BAR.prop("calories", 0), 1e-9);
        assertEquals(ItemType.Slot.AXE, ItemType.ICE_AXE.slot);
        assertEquals(ItemType.Use.COOK, ItemType.DRIED_MEAL.use);
    }

    @Test void unknownIdBecomesPlaceholderThatKeepsItsId() {
        ItemType m = ItemRegistry.getOrMissing("gone_mod:magic_rock");
        assertTrue(m.isMissing());
        assertFalse(m.isDefined());
        assertEquals("gone_mod:magic_rock", m.id.toString());
        assertSame(m, ItemRegistry.getOrMissing("gone_mod:magic_rock"));
        assertNull(ItemRegistry.getOrMissing("../zle"));
        assertNull(ItemRegistry.get("gone_mod:magic_rock"));
    }

    @Test void duplicateIdsAreRejectedAndFirstSourceWins() {
        ItemSource a = new ItemSource("dupmod", "mod:dupmod"), b = new ItemSource("dupmod", "mod:dupmod2");
        a.files.put("x.json", "{\"schemaVersion\":1,\"id\":\"dupmod:x\",\"weight\":1}");
        b.files.put("x.json", "{\"schemaVersion\":1,\"id\":\"dupmod:x\",\"weight\":9}");
        try {
            ItemRegistry.reload(List.of(a, b));
            assertEquals(1f, ItemRegistry.get("dupmod:x").weight, 0f);
            boolean conflict = false;
            for (String d : ItemRegistry.diagnostics()) if (d.contains("konflikt id dupmod:x")) conflict = true;
            assertTrue(conflict);
        } finally {
            ItemRegistry.reload(List.of());
        }
        assertTrue(ItemRegistry.getOrMissing("dupmod:x").isMissing());
    }

    // ---------------------------------------------------------------- 0.3.3

    @Test void baseDataLoadsWithoutErrorsOrWarnings() {
        ItemRegistry.reload(List.of());
        assertEquals(0, ItemRegistry.errorCount(), ItemRegistry.issues().toString());
        assertEquals(0, Diagnostic.count(ItemRegistry.issues(), Diagnostic.Level.WARNING), ItemRegistry.issues().toString());
    }

    @Test void duplicateIdIsStructuredErrorPointingToBothFiles() {
        ItemSource a = new ItemSource("dup2", "mods/dup2");
        a.files.put("data/items/a.json", "{\"schemaVersion\":1,\"id\":\"dup2:x\",\"weight\":1}");
        a.files.put("data/items/b.json", "{\"schemaVersion\":1,\"id\":\"dup2:x\",\"weight\":2}");
        try {
            ItemRegistry.reload(List.of(a));
            Diagnostic found = null;
            for (Diagnostic d : ItemRegistry.issues()) if (d.category == Diagnostic.Category.ITEM_REGISTRY && d.field.equals("id")) found = d;
            assertNotNull(found, ItemRegistry.issues().toString());
            assertEquals(Diagnostic.Level.ERROR, found.level);
            assertEquals("mods/dup2/data/items/b.json", found.source);
            assertTrue(found.reason.contains("mods/dup2/data/items/a.json"), found.reason);
            assertEquals(1, ItemRegistry.errorCount());
            assertEquals("mods/dup2/data/items/a.json", ItemRegistry.sourceFile(ItemRegistry.get("dup2:x")));
        } finally {
            ItemRegistry.reload(List.of());
        }
    }

    @Test void duplicateLegacyNameKeepsFirstMapping() {
        ItemSource extra = new ItemSource("summit", "test:summit-extra");
        extra.files.put("other.json", "{\"schemaVersion\":1,\"id\":\"summit:other_axe\",\"legacyNames\":[\"ICE_AXE\"]}");
        try {
            ItemRegistry.reload(List.of(extra));
            assertSame(ItemType.ICE_AXE, ItemRegistry.byName("ICE_AXE"));
            boolean reported = false;
            for (Diagnostic d : ItemRegistry.issues())
                if (d.isError() && d.field.equals("legacyNames") && d.reason.contains("ICE_AXE")) reported = true;
            assertTrue(reported, ItemRegistry.issues().toString());
        } finally {
            ItemRegistry.reload(List.of());
        }
        assertTrue(ItemRegistry.getOrMissing("summit:other_axe").isMissing());
    }

    @Test void rejectedItemIsSummarizedAsInfoNotCountedTwice() {
        ItemSource s = new ItemSource("cnt", "mods/cnt");
        s.files.put("data/items/bad.json", "{\"schemaVersion\":1,\"id\":\"cnt:bad\",\"weight\":-5,\"category\":\"magia\"}");
        try {
            ItemRegistry.reload(List.of(s));
            assertEquals(2, ItemRegistry.errorCount());
            assertEquals(1, Diagnostic.count(ItemRegistry.issues(), Diagnostic.Level.INFO));
            assertNull(ItemRegistry.get("cnt:bad"));
        } finally {
            ItemRegistry.reload(List.of());
        }
    }

    @Test void indexIsValidated() {
        List<Diagnostic> out = new ArrayList<>();
        List<String> names = ItemRegistry.readIndex("{\"schemaVersion\":1,\"items\":[\"a\",\"a\",\"B\",\"../x\",5,\"c\"]}", "index.json", out);
        assertEquals(List.of("a", "c"), names);
        assertEquals(4, Diagnostic.count(out, Diagnostic.Level.ERROR), out.toString());

        out.clear();
        assertTrue(ItemRegistry.readIndex("{\"schemaVersion\":2,\"items\":\"a\"}", "index.json", out).isEmpty());
        assertEquals(2, Diagnostic.count(out, Diagnostic.Level.ERROR), out.toString());

        out.clear();
        ItemRegistry.readIndex("{\"items\":[]}", "index.json", out);
        assertEquals(1, Diagnostic.count(out, Diagnostic.Level.WARNING));
        assertThrows(game.util.Json.JsonException.class, () -> ItemRegistry.readIndex("{\"items\":[", "index.json", new ArrayList<>()));
    }

    @Test void reloadKeepsHandleIdentityForBaseItems() {
        ItemType before = ItemType.ICE_AXE;
        ItemRegistry.reload(List.of());
        assertSame(before, ItemRegistry.get("summit:ice_axe"));
        assertTrue(before.isDefined());
    }
}
