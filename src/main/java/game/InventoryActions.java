package game;

import game.items.ChargeType;
import game.items.ItemType;

/**
 * Operacje ekranu ekwipunku (0.3.4) bez myszy i bez OpenGL - przeciagnij i upusc, szybki transfer, dzielenie stosu,
 * sortowanie, pasek szybkiego dostepu. {@link InventoryScreen} zamienia klikniecia na wywolania tych metod;
 * testy JUnit sprawdzaja je bezposrednio. Kazda operacja jest "wszystko albo nic" (nic nie ginie, nic sie nie powiela).
 */
public final class InventoryActions {
    private InventoryActions() {}

    public enum Zone { NONE, PACK, WORN, DEPOT, QUICK }

    /**
     * Upuszczenie przeciaganego elementu {@code (from, fi)} na {@code (to, ti)}. Indeksy: PACK/DEPOT = slot ekwipunku,
     * WORN = {@code ItemType.Slot.ordinal()}, QUICK = numer slotu 0..4. {@code to == NONE} = upuszczenie poza panelami
     * (anuluje; dla paska szybkiego dostepu - usuwa przypisanie). Zwraca true, gdy cos sie zmienilo.
     */
    public static boolean drop(Expedition ex, Inventory depot, Zone from, int fi, Zone to, int ti) {
        if (from == Zone.QUICK) {
            if (fi < 0 || fi >= Expedition.QUICK_SLOTS) return false;
            if (to == Zone.QUICK) return swapQuick(ex, fi, ti);
            if (to == Zone.NONE) { boolean had = ex.quick[fi] != null; ex.quick[fi] = null; return had; }
            return false;
        }
        Inventory src = inv(ex, depot, from);
        switch (to) {
            case QUICK: {
                if (from == Zone.WORN || src == null) return false;
                Stack s = src.get(fi);
                return s != null && assignQuick(ex, ti, s.type);
            }
            case WORN: {
                if (ti < 0 || ti >= ItemType.Slot.values().length) return false;
                ItemType.Slot slot = ItemType.Slot.values()[ti];
                if (from == Zone.WORN) return false;
                return src != null && ex.equipFrom(src, fi, slot);
            }
            case PACK:
            case DEPOT: {
                Inventory dst = inv(ex, depot, to);
                if (dst == null) return false;
                if (from == Zone.WORN) {
                    if (fi < 0 || fi >= ItemType.Slot.values().length) return false;
                    return ex.unequipInto(ItemType.Slot.values()[fi], dst, ti);
                }
                if (src == null) return false;
                if (ti < 0) ti = dst.firstFree();                   // pusta komorka widoku filtrowanego
                if (ti < 0) return false;
                return Inventory.transferTo(src, fi, dst, ti) > 0;
            }
            default:
                return false;
        }
    }

    /** Szybki transfer (Shift + klik): plecak -> depozyt albo depozyt -> plecak, caly stos. */
    public static boolean quickTransfer(Expedition ex, Inventory depot, Zone from, int idx) {
        if (depot == null) return false;
        if (from == Zone.PACK) return Inventory.transfer(ex.pack, idx, depot);
        if (from == Zone.DEPOT) return Inventory.transfer(depot, idx, ex.pack);
        return false;
    }

    /** Czy stos mozna dzielic (wiecej niz 1 sztuka, bez ladunku - ladunek nie dzieli sie na czesci). */
    public static boolean canSplit(Stack s) {
        return s != null && s.count > 1 && s.type.chargeType == ChargeType.NONE;
    }

    /** Oddziela polowe stosu (zaokraglona w dol) do pierwszego wolnego slotu. Zwraca indeks nowego stosu albo -1. */
    public static int splitHalf(Inventory inv, int i) {
        Stack s = inv.get(i);
        if (!canSplit(s)) return -1;
        return inv.split(i, s.count / 2);
    }

    /** Oddziela jedna sztuke do pierwszego wolnego slotu. Zwraca indeks nowego stosu albo -1. */
    public static int splitOne(Inventory inv, int i) {
        Stack s = inv.get(i);
        if (!canSplit(s)) return -1;
        return inv.split(i, 1);
    }

    /** Przypisuje typ przedmiotu do slotu szybkiego dostepu (ten sam typ tylko w jednym slocie). */
    public static boolean assignQuick(Expedition ex, int q, ItemType t) {
        if (q < 0 || q >= Expedition.QUICK_SLOTS || t == null) return false;
        if (ex.quick[q] == t) return false;
        for (int o = 0; o < Expedition.QUICK_SLOTS; o++) if (ex.quick[o] == t) ex.quick[o] = null;
        ex.quick[q] = t;
        return true;
    }

    /** Zamienia przypisania dwoch slotow szybkiego dostepu (przeciagniecie miedzy slotami). */
    public static boolean swapQuick(Expedition ex, int a, int b) {
        if (a == b || a < 0 || b < 0 || a >= Expedition.QUICK_SLOTS || b >= Expedition.QUICK_SLOTS) return false;
        if (ex.quick[a] == null && ex.quick[b] == null) return false;
        ItemType t = ex.quick[a];
        ex.quick[a] = ex.quick[b];
        ex.quick[b] = t;
        return true;
    }

    /** Liczba stosow w ekwipunku pasujacych do filtra kategorii (null = wszystkie) - licznik na zakladce. */
    public static int countIn(Inventory inv, ItemType.Cat filter) {
        if (inv == null) return 0;
        int n = 0;
        for (int i = 0; i < inv.size(); i++) if (Inventory.matches(inv.get(i), filter)) n++;
        return n;
    }

    private static Inventory inv(Expedition ex, Inventory depot, Zone z) {
        if (z == Zone.PACK) return ex.pack;
        if (z == Zone.DEPOT) return depot;
        return null;
    }
}
