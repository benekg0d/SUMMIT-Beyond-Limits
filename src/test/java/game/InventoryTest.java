package game;

import game.items.ItemRegistry;
import game.items.ItemType;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class InventoryTest {
    @Test void weightLimitIsEnforced() {
        Inventory inv = new Inventory(18);
        inv.setCapacityKg(10f);
        int notAdded = inv.add(ItemType.TENT, 5, 0f);                 // 3.5 kg sztuka -> mieszcza sie 2
        assertEquals(3, notAdded);
        assertEquals(2, inv.count(ItemType.TENT));
        assertTrue(inv.weightKg() <= 10f);
    }

    @Test void stackableItemsMergeUpToStackMax() {
        Inventory inv = new Inventory(4);
        assertEquals(0, inv.add(ItemType.ICE_SCREW, 25, 0f));
        assertEquals(10, inv.get(0).count);
        assertEquals(10, inv.get(1).count);
        assertEquals(5, inv.get(2).count);
        assertEquals(25, inv.count(ItemType.ICE_SCREW));
    }

    @Test void fullInventoryReportsLeftoverWithoutLosingItems() {
        Inventory inv = new Inventory(2);
        assertEquals(0, inv.add(ItemType.HELMET, 1, 100f));
        assertEquals(0, inv.add(ItemType.BOOTS, 1, 100f));
        assertEquals(1, inv.add(ItemType.GLOVES, 1, 100f));
        assertEquals(2, inv.all().size());
    }

    @Test void splitAndMergeConserveCounts() {
        Inventory inv = new Inventory(6);
        inv.add(ItemType.ENERGY_BAR, 8, 0f);
        int to = inv.split(0, 3);
        assertEquals(1, to);
        assertEquals(5, inv.get(0).count);
        assertEquals(3, inv.get(1).count);
        assertNotEquals0(inv.get(0).uid, inv.get(1).uid);
        assertTrue(inv.merge(1, 0));
        assertEquals(8, inv.get(0).count);
        assertNull(inv.get(1));
        assertEquals(-1, inv.split(0, 8));        // nie mozna oderwac calosci
        assertEquals(-1, inv.split(0, 0));
        assertEquals(-1, inv.split(0, -2));
    }

    private static void assertNotEquals0(long a, long b) { assertTrue(a != b); }

    @Test void moveSwapsOrMerges() {
        Inventory inv = new Inventory(5);
        inv.add(ItemType.HELMET, 1, 100f);
        inv.add(ItemType.BOOTS, 1, 100f);
        assertTrue(inv.move(0, 3));
        assertNull(inv.get(0));
        assertSame(ItemType.HELMET, inv.get(3).type);
        assertTrue(inv.move(1, 3));               // zamiana
        assertSame(ItemType.BOOTS, inv.get(3).type);
        assertSame(ItemType.HELMET, inv.get(1).type);
        assertFalse(inv.move(2, 2));
        assertFalse(inv.move(-1, 2));
        assertFalse(inv.move(0, 99));
    }

    @Test void transferIsAllOrNothing() {
        Inventory src = new Inventory(4), dst = new Inventory(4);
        dst.setCapacityKg(5f);
        src.add(ItemType.TENT, 1, 0f);            // 3.5 kg
        src.add(ItemType.TENT, 1, 0f);
        assertTrue(Inventory.transfer(src, 0, dst));
        assertFalse(Inventory.transfer(src, 1, dst));     // przekroczylby udzwig - zostaje w zrodle
        assertEquals(1, src.count(ItemType.TENT));
        assertEquals(1, dst.count(ItemType.TENT));
        Inventory fullDst = new Inventory(1);
        fullDst.add(ItemType.HELMET, 1, 100f);
        assertFalse(Inventory.transfer(src, 1, fullDst));
        assertEquals(1, src.count(ItemType.TENT));
    }

    @Test void addingWholeStackKeepsWearAndCharge() {
        Inventory inv = new Inventory(4);
        Stack worn = new Stack(ItemType.ICE_AXE, 1, 100f);
        worn.durability = 37f;
        long uid = worn.uid;
        assertTrue(inv.add(worn));
        assertEquals(37f, inv.get(0).durability, 0f);
        assertEquals(uid, inv.get(0).uid);
        Stack bottle = new Stack(ItemType.OXYGEN_BOTTLE, 1, 42f);
        assertTrue(inv.add(bottle));
        assertEquals(42f, inv.find(ItemType.OXYGEN_BOTTLE, -1f).charge, 0f);
    }

    @Test void sanitizeRepairsBadValues() {
        Inventory inv = new Inventory(4);
        Stack s = new Stack(ItemType.ICE_SCREW, 3, 0f);
        inv.set(0, s);
        s.count = 9999;
        Stack w = new Stack(ItemType.ICE_AXE, 1, 100f);
        w.durability = Float.NaN;
        inv.set(1, w);
        Stack n = new Stack(ItemType.FUEL, 1, 100f);
        n.charge = -50f;
        inv.set(2, n);
        Stack dup = new Stack(ItemType.HELMET, 1, 100f);
        dup.uid = w.uid;
        inv.set(3, dup);
        assertFalse(inv.validate().isEmpty());
        assertEquals(10, s.count);
        assertEquals(0f, w.durability, 0f);
        assertEquals(0f, n.charge, 0f);
        Set<Long> uids = new HashSet<>();
        for (Stack x : inv.all()) assertTrue(uids.add(x.uid));
    }

    @Test void constructorNeverProducesInvalidValues() {
        Stack a = new Stack(ItemType.FUEL, 1, Float.NaN);
        assertEquals(0f, a.charge, 0f);
        Stack b = new Stack(ItemType.FUEL, 1, Float.POSITIVE_INFINITY);
        assertEquals(0f, b.charge, 0f);
        Stack c = new Stack(ItemType.FUEL, 1, 1e9f);
        assertEquals(100f, c.charge, 0f);
    }

    @Test void jsonRoundTripPreservesEverythingIncludingMissingItems() {
        Inventory inv = new Inventory(10);
        inv.add(ItemType.ICE_SCREW, 14, 0f);
        Stack axe = new Stack(ItemType.ICE_AXE, 1, 100f);
        axe.durability = 61f;
        inv.add(axe);
        inv.add(ItemType.WATER_BOTTLE, 1, 3f);
        inv.set(9, new Stack(ItemRegistry.getOrMissing("gone:thing"), 1, 0f));
        String before = inv.encode();
        Inventory copy = new Inventory(10);
        copy.fromJson((java.util.List<Object>) game.util.Json.parseObject("{\"l\":" + game.util.Json.write(inv.toJson()) + "}").get("l"));
        assertEquals(before, copy.encode());
        assertEquals("gone:thing", copy.get(9).type.id.toString());
        assertTrue(copy.get(9).type.isMissing());
    }

    @Test void sortGroupsByCategoryAndMergesStacks() {
        Inventory inv = new Inventory(10);
        inv.add(ItemType.CHOCOLATE, 2, 0f);
        inv.add(ItemType.HELMET, 1, 100f);
        inv.set(5, new Stack(ItemType.CHOCOLATE, 3, 0f));
        inv.sort();
        assertEquals(2, inv.all().size());
        assertEquals(5, inv.count(ItemType.CHOCOLATE));
        assertNotNull(inv.get(0));
        assertNull(inv.get(2));
    }

    @Test void legacyDecodeMapsOldEnumNames() {
        Inventory inv = new Inventory(18);
        inv.decodeLegacy("0:ICE_AXE:1:87.5;1:ENERGY_BAR:4:0.0;2:MOD_RZECZ:1:0.0;99:HELMET:1:1;3:WATER_BOTTLE:1:3.0");
        assertSame(ItemType.ICE_AXE, inv.get(0).type);
        assertEquals(87.5f, inv.get(0).durability, 1e-4f);
        assertEquals(4, inv.get(1).count);
        assertTrue(inv.get(2).type.isMissing());                 // nieznany przedmiot nie ginie
        assertEquals(3f, inv.get(3).charge, 0f);
    }

    @Test void flagAndChargeTypeQueriesWork() {
        Inventory inv = new Inventory(8);
        inv.add(ItemType.STOVE, 1, 0f);
        inv.add(ItemType.FUEL, 1, 70f);
        inv.add(ItemType.FUEL, 1, 20f);
        assertTrue(inv.hasFlag("stove"));
        assertFalse(inv.hasFlag("oxygenMask"));
        assertEquals(90f, inv.totalCharge(game.items.ChargeType.FUEL), 1e-4f);
        assertEquals(30f, inv.drain(game.items.ChargeType.FUEL, 30f), 1e-4f);
        assertEquals(60f, inv.totalCharge(game.items.ChargeType.FUEL), 1e-4f);
        assertEquals(20f, inv.findLeastCharged(game.items.ChargeType.FUEL).charge, 1e-4f);
    }
}
