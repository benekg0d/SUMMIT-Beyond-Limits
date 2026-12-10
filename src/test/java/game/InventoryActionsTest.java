package game;

import game.InventoryActions.Zone;
import game.items.ItemType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 0.3.4: operacje ekranu ekwipunku - przeciagnij i upusc, dzielenie, pasek szybkiego dostepu, zachowanie liczby sztuk. */
public class InventoryActionsTest {

    private static Expedition ex() {
        Expedition e = new Expedition(1L);
        e.pack.clear();
        java.util.Arrays.fill(e.quick, null);
        return e;
    }

    private static int total(Inventory a, Inventory b, ItemType t) { return a.count(t) + (b == null ? 0 : b.count(t)); }

    @Test void dragWithinPackMovesMergesAndSwaps() {
        Expedition e = ex();
        e.pack.set(0, Stack.of(ItemType.ENERGY_BAR, 4));
        e.pack.set(1, Stack.of(ItemType.HELMET, 1));
        e.pack.set(5, Stack.of(ItemType.ENERGY_BAR, 8));
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 0, Zone.PACK, 7));           // na pusty slot
        assertNull(e.pack.get(0));
        assertEquals(4, e.pack.get(7).count);
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 7, Zone.PACK, 5));           // scalanie do limitu 10
        assertEquals(10, e.pack.get(5).count);
        assertEquals(2, e.pack.get(7).count);
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 1, Zone.PACK, 5));           // zamiana
        assertEquals(ItemType.HELMET, e.pack.get(5).type);
        assertEquals(ItemType.ENERGY_BAR, e.pack.get(1).type);
        assertEquals(12, e.pack.count(ItemType.ENERGY_BAR));
        assertFalse(InventoryActions.drop(e, null, Zone.PACK, 3, Zone.PACK, 4), "pusty slot zrodla");
    }

    @Test void dragBetweenPackAndDepotRespectsWeightAndNeverLosesItems() {
        Expedition e = ex();
        Inventory depot = new Inventory(Expedition.PACK_SLOTS);
        e.pack.setCapacityKg(2f);
        depot.set(3, Stack.of(ItemType.TENT, 1));                          // 3.5 kg - nie zmiesci sie w plecaku
        assertFalse(InventoryActions.drop(e, depot, Zone.DEPOT, 3, Zone.PACK, 0));
        assertEquals(ItemType.TENT, depot.get(3).type);
        assertNull(e.pack.get(0));

        depot.set(4, Stack.of(ItemType.ENERGY_BAR, 10));                   // 0.1 kg/szt. -> wchodzi tylko czesc
        e.pack.set(2, Stack.of(ItemType.HELMET, 1));
        float helmetKg = e.pack.weightKg();
        e.pack.setCapacityKg(helmetKg + 0.55f);                            // miejsce na 5 batonow
        assertTrue(InventoryActions.drop(e, depot, Zone.DEPOT, 4, Zone.PACK, 0));
        int moved = e.pack.count(ItemType.ENERGY_BAR);
        assertEquals(5, moved, "czesciowy transfer");
        assertTrue(e.pack.weightKg() <= e.pack.getCapacityKg() + 1e-4f);
        assertEquals(10, total(e.pack, depot, ItemType.ENERGY_BAR));
        assertTrue(helmetKg < e.pack.weightKg());

        // z plecaka do depozytu (bez limitu), na konkretny slot; zamiana z namiotem odrzucona (plecak by sie przeciazyl)
        assertFalse(InventoryActions.drop(e, depot, Zone.PACK, 2, Zone.DEPOT, 3));
        assertEquals(ItemType.HELMET, e.pack.get(2).type);
        assertTrue(InventoryActions.drop(e, depot, Zone.PACK, 2, Zone.DEPOT, 9));
        assertEquals(ItemType.HELMET, depot.get(9).type);
        assertNull(e.pack.get(2));
    }

    @Test void dragOntoWornSlotEquipsOnlyMatchingItems() {
        Expedition e = ex();
        e.pack.set(0, Stack.of(ItemType.DOWN_JACKET, 1));
        e.pack.set(1, Stack.of(ItemType.ENERGY_BAR, 3));
        Stack oldJacket = e.wornIn(ItemType.Slot.JACKET);
        assertFalse(InventoryActions.drop(e, null, Zone.PACK, 1, Zone.WORN, ItemType.Slot.JACKET.ordinal()));
        assertFalse(InventoryActions.drop(e, null, Zone.PACK, 0, Zone.WORN, ItemType.Slot.HELMET.ordinal()));
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 0, Zone.WORN, ItemType.Slot.JACKET.ordinal()));
        assertEquals(ItemType.DOWN_JACKET, e.wornIn(ItemType.Slot.JACKET).type);
        assertSame(oldJacket, e.pack.get(0), "poprzednia kurtka trafia w miejsce nowej");
        // zdjecie na wybrany pusty slot
        assertTrue(InventoryActions.drop(e, null, Zone.WORN, ItemType.Slot.HELMET.ordinal(), Zone.PACK, 10));
        assertNull(e.wornIn(ItemType.Slot.HELMET));
        assertEquals(ItemType.HELMET, e.pack.get(10).type);
        // zdjecie na zajety slot z innym przedmiotem - odmowa
        assertFalse(InventoryActions.drop(e, null, Zone.WORN, ItemType.Slot.GLOVES.ordinal(), Zone.PACK, 1));
        assertNotNull(e.wornIn(ItemType.Slot.GLOVES));
    }

    @Test void removingBackpackChangesCapacity() {
        Expedition e = ex();
        float big = e.capacityKg();
        assertTrue(InventoryActions.drop(e, null, Zone.WORN, ItemType.Slot.BACKPACK.ordinal(), Zone.PACK, 0));
        assertEquals(Expedition.POCKET_KG, e.capacityKg(), 1e-4f);
        assertTrue(big > e.capacityKg());
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 0, Zone.WORN, ItemType.Slot.BACKPACK.ordinal()));
        assertEquals(big, e.capacityKg(), 1e-4f);
    }

    @Test void quickBarAssignSwapAndClear() {
        Expedition e = ex();
        e.pack.set(0, Stack.of(ItemType.CHOCOLATE, 2));
        e.pack.set(1, Stack.of(ItemType.DIAMOX, 2));
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 0, Zone.QUICK, 2));
        assertEquals(ItemType.CHOCOLATE, e.quick[2]);
        assertTrue(InventoryActions.drop(e, null, Zone.PACK, 0, Zone.QUICK, 4));      // ten sam typ tylko w jednym slocie
        assertNull(e.quick[2]);
        assertEquals(ItemType.CHOCOLATE, e.quick[4]);
        InventoryActions.assignQuick(e, 0, ItemType.DIAMOX);
        assertTrue(InventoryActions.drop(e, null, Zone.QUICK, 0, Zone.QUICK, 4));     // zamiana slotow paska
        assertEquals(ItemType.CHOCOLATE, e.quick[0]);
        assertEquals(ItemType.DIAMOX, e.quick[4]);
        assertTrue(InventoryActions.drop(e, null, Zone.QUICK, 4, Zone.NONE, -1));     // upuszczenie poza panelem
        assertNull(e.quick[4]);
        assertFalse(InventoryActions.drop(e, null, Zone.WORN, 0, Zone.QUICK, 1), "wyposazenie nie trafia na pasek");
        assertEquals(2, e.pack.count(ItemType.CHOCOLATE), "pasek nie przenosi przedmiotow");
    }

    @Test void splittingConservesCountAndSkipsChargedItems() {
        Expedition e = ex();
        e.pack.set(0, Stack.of(ItemType.ENERGY_BAR, 7));
        int a = InventoryActions.splitHalf(e.pack, 0);
        assertEquals(1, a);
        assertEquals(4, e.pack.get(0).count);
        assertEquals(3, e.pack.get(1).count);
        int b = InventoryActions.splitOne(e.pack, 0);
        assertEquals(2, b);
        assertEquals(1, e.pack.get(2).count);
        assertEquals(7, e.pack.count(ItemType.ENERGY_BAR));
        e.pack.set(5, Stack.of(ItemType.WATER_BOTTLE, 1));
        assertFalse(InventoryActions.canSplit(e.pack.get(5)));
        assertEquals(-1, InventoryActions.splitHalf(e.pack, 5));
        // brak wolnego miejsca
        Inventory full = new Inventory(2);
        full.set(0, Stack.of(ItemType.ENERGY_BAR, 4));
        full.set(1, Stack.of(ItemType.HELMET, 1));
        assertEquals(-1, InventoryActions.splitOne(full, 0));
        assertEquals(4, full.get(0).count);
    }

    @Test void shiftClickTransfersWholeStack() {
        Expedition e = ex();
        Inventory depot = new Inventory(Expedition.PACK_SLOTS);
        e.pack.set(3, Stack.of(ItemType.ICE_SCREW, 6));
        assertTrue(InventoryActions.quickTransfer(e, depot, Zone.PACK, 3));
        assertEquals(6, depot.count(ItemType.ICE_SCREW));
        assertTrue(InventoryActions.quickTransfer(e, depot, Zone.DEPOT, 0));
        assertEquals(6, e.pack.count(ItemType.ICE_SCREW));
        assertFalse(InventoryActions.quickTransfer(e, null, Zone.PACK, 0));
    }

    @Test void stacksWithDifferentChargeDoNotMerge() {
        Inventory inv = new Inventory(4);
        Stack a = new Stack(ItemType.ENERGY_BAR, 2, 0f, 0f);
        Stack b = new Stack(ItemType.ENERGY_BAR, 2, 0f, 0f);
        assertTrue(Inventory.canStack(a, b));
        assertFalse(Inventory.canStack(Stack.of(ItemType.HELMET, 1), Stack.of(ItemType.HELMET, 1)), "maxStack 1");
        inv.set(0, a);
        inv.set(1, b);
        assertEquals(2, Inventory.transferTo(inv, 0, inv, 1));
        assertEquals(4, inv.get(1).count);
        assertNull(inv.get(0));
    }

    @Test void categoryCounts() {
        Expedition e = ex();
        e.pack.set(0, Stack.of(ItemType.ENERGY_BAR, 4));
        e.pack.set(1, Stack.of(ItemType.CHOCOLATE, 1));
        e.pack.set(2, Stack.of(ItemType.ROPE, 1));
        assertEquals(3, InventoryActions.countIn(e.pack, null));
        assertEquals(2, InventoryActions.countIn(e.pack, ItemType.Cat.FOOD));
        assertEquals(1, InventoryActions.countIn(e.pack, ItemType.Cat.CLIMB));
        assertEquals(0, InventoryActions.countIn(null, null));
    }
}
