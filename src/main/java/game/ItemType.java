package game;

/**
 * Katalog przedmiotow (0.3.1). Kazdy przedmiot ma kategorie (zakladki ekwipunku), mase, opcjonalny "ladunek"
 * (wytrzymalosc sprzetu, tlen w butli, paliwo, woda w butelce, metry liny), wielkosc stosu i - jesli da sie go
 * zalozyc - slot wyposazenia. Teksty (nazwa, opis) leza w lang/*.properties: item.NAZWA.name / item.NAZWA.desc.
 */
public enum ItemType {
    //            kategoria     kg     ladunek stos  slot            uzycie
    HELMET      (Cat.CLOTHES,  0.40f, 100f, 1,  Slot.HELMET,    Use.NONE,   0xFFE8E0D0),
    GOGGLES     (Cat.CLOTHES,  0.20f, 100f, 1,  Slot.GOGGLES,   Use.NONE,   0xFF9FD4F0),
    LIGHT_JACKET(Cat.CLOTHES,  0.70f, 100f, 1,  Slot.JACKET,    Use.NONE,   0xFFE08A3C),
    DOWN_JACKET (Cat.CLOTHES,  1.40f, 100f, 1,  Slot.JACKET,    Use.NONE,   0xFFD9482F),
    GLOVES      (Cat.CLOTHES,  0.30f, 100f, 1,  Slot.GLOVES,    Use.NONE,   0xFF5B6B7A),
    BOOTS       (Cat.CLOTHES,  1.90f, 100f, 1,  Slot.BOOTS,     Use.NONE,   0xFF7A5A3A),

    PACK_SMALL  (Cat.SURVIVAL, 0.90f, 100f, 1,  Slot.BACKPACK,  Use.NONE,   0xFF4F7FB0),
    PACK_LARGE  (Cat.SURVIVAL, 1.80f, 100f, 1,  Slot.BACKPACK,  Use.NONE,   0xFF2F5F9F),

    HARNESS     (Cat.CLIMB,    0.40f, 100f, 1,  Slot.HARNESS,   Use.NONE,   0xFFE0B040),
    CRAMPONS    (Cat.CLIMB,    0.90f, 100f, 1,  Slot.CRAMPONS,  Use.NONE,   0xFFB8C4D0),
    ICE_AXE     (Cat.CLIMB,    0.60f, 100f, 1,  Slot.AXE,       Use.NONE,   0xFFC8D0D8),
    ROPE        (Cat.CLIMB,    3.00f,  60f, 1,  null,           Use.NONE,   0xFF3FA66B),
    ICE_SCREW   (Cat.CLIMB,    0.15f,   0f, 10, null,           Use.NONE,   0xFF8FC8E8),

    OXYGEN_BOTTLE(Cat.SURVIVAL,3.00f, 100f, 1,  null,           Use.OXYGEN, 0xFF4AA8E8),
    O2_MASK     (Cat.SURVIVAL, 0.40f,   0f, 1,  null,           Use.NONE,   0xFF6FB6D8),
    FUEL        (Cat.SURVIVAL, 0.50f, 100f, 1,  null,           Use.NONE,   0xFFE8742A),
    WATER_BOTTLE(Cat.SURVIVAL, 0.25f,   5f, 1,  null,           Use.DRINK,  0xFF3FB4E0),
    TENT        (Cat.SURVIVAL, 3.50f,   0f, 1,  null,           Use.PITCH,  0xFFE0782C),

    STOVE       (Cat.TOOLS,    0.80f,   0f, 1,  null,           Use.MELT,   0xFFB0B8C0),
    FIRST_AID   (Cat.TOOLS,    0.50f,   0f, 3,  null,           Use.HEAL,   0xFFE04848),
    DEXAMETHASONE(Cat.TOOLS,   0.05f,   0f, 6,  null,           Use.DEX,    0xFFF0F0F0),
    DIAMOX      (Cat.TOOLS,    0.02f,   0f, 10, null,           Use.DIAMOX, 0xFFF0E0A0),

    ENERGY_BAR  (Cat.FOOD,     0.10f,   0f, 10, null,           Use.EAT,    0xFFFFAA50),
    CHOCOLATE   (Cat.FOOD,     0.10f,   0f, 8,  null,           Use.EAT,    0xFF8A5A3C),
    DRIED_MEAL  (Cat.FOOD,     0.25f,   0f, 6,  null,           Use.COOK,   0xFFD8A24A);

    public enum Cat { CLIMB, CLOTHES, SURVIVAL, FOOD, TOOLS }

    /** Sloty wyposazenia (kolejnosc = kolejnosc w zapisie). */
    public enum Slot { HELMET, GOGGLES, JACKET, GLOVES, BACKPACK, HARNESS, BOOTS, CRAMPONS, AXE }

    public enum Use { NONE, DRINK, EAT, COOK, MELT, PITCH, OXYGEN, HEAL, DEX, DIAMOX }

    public final Cat cat;
    public final float weight;        // kg za sztuke (bez zawartosci)
    public final float maxCharge;     // 0 = brak ladunku
    public final int stackMax;
    public final Slot slot;           // null = nie zakladany
    public final Use use;
    public final int color;           // kolor ikony (ARGB)

    ItemType(Cat cat, float weight, float maxCharge, int stackMax, Slot slot, Use use, int color) {
        this.cat = cat;
        this.weight = weight;
        this.maxCharge = maxCharge;
        this.stackMax = stackMax;
        this.slot = slot;
        this.use = use;
        this.color = color;
    }

    public boolean stackable() { return stackMax > 1; }

    /** Czy "ladunek" oznacza wytrzymalosc (sprzet), a nie zawartosc. */
    public boolean wearable() {
        return slot != null;
    }

    /** Udzwig plecaka w kg (0 = nie jest plecakiem). */
    public float packCapacity() {
        switch (this) {
            case PACK_LARGE: return 35f;
            case PACK_SMALL: return 20f;
            default: return 0f;
        }
    }

    public static ItemType byName(String n) {
        try { return valueOf(n); } catch (IllegalArgumentException e) { return null; }
    }
}
