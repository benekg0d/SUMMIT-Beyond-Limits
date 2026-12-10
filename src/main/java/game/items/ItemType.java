package game.items;

import game.Lang;
import game.util.ResourceId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Typ przedmiotu (0.3.2): uchwyt do definicji wczytanej z JSON przez {@link ItemRegistry}. Uchwyt jest stabilny
 * (jedna instancja na id), wiec porownania {@code ==} dzialaja, a przeladowanie zasobow aktualizuje pola w miejscu.
 * Stale ({@link #ICE_AXE} itd.) to uchwyty przedmiotow bazowych "summit:*".
 * <p>
 * "Przedmiot nieznany" ({@link #isMissing()}) powstaje przy wczytaniu zapisu z przedmiotem z niezaladowanego
 * moda - zachowuje id, wiec dane nie przepadaja i wracaja po wlaczeniu moda.
 */
public final class ItemType {

    public enum Cat { CLIMB, CLOTHES, SURVIVAL, FOOD, TOOLS }

    /** Sloty wyposazenia (kolejnosc = indeks w tablicy {@code Expedition.worn}). */
    public enum Slot { HELMET, GOGGLES, JACKET, GLOVES, BACKPACK, HARNESS, BOOTS, CRAMPONS, AXE }

    public enum Use { NONE, DRINK, EAT, COOK, MELT, PITCH, OXYGEN, HEAL, DEX, DIAMOX }

    public final ResourceId id;
    public Cat cat = Cat.TOOLS;
    public float weight;              // kg za sztuke (bez zawartosci)
    public int stackMax = 1;
    public float maxDurability;       // 0 = nie zuzywa sie
    public ChargeType chargeType = ChargeType.NONE;
    public float maxCharge;           // 0 = brak ladunku
    public float chargeWeightKg;      // kg na jednostke ladunku
    public Slot slot;                 // null = nie zakladany
    public Use use = Use.NONE;
    public int color = 0xFFB0B8C0;    // ARGB
    public ResourceId icon;
    public ResourceId model;
    public String nameKey, descKey;
    public String source = "summit";
    public Set<String> actions = Collections.emptySet();
    private Map<String, Double> props = Collections.emptyMap();
    private boolean defined;          // false: uchwyt bez definicji
    private boolean missing;          // true: przedmiot z niezaladowanego moda

    ItemType(ResourceId id) {
        this.id = id;
        this.nameKey = "item." + id.namespace + "." + id.path + ".name";
        this.descKey = "item." + id.namespace + "." + id.path + ".desc";
    }

    synchronized void apply(ItemDefinition d) {
        cat = d.category; weight = d.weight; stackMax = d.maxStack; maxDurability = d.maxDurability;
        chargeType = d.chargeType; maxCharge = d.maxCharge; chargeWeightKg = d.chargeWeightKg;
        slot = d.slot; use = d.use; color = d.color; icon = d.icon; model = d.model;
        nameKey = d.nameKey; descKey = d.descKey; source = d.source;
        actions = Collections.unmodifiableSet(new java.util.LinkedHashSet<>(d.actions));
        props = Collections.unmodifiableMap(new LinkedHashMap<>(d.props));
        defined = true;
        missing = false;
    }

    synchronized void markMissing() {
        defined = false;
        missing = true;
        weight = 0.1f; stackMax = 1; color = 0xFF70747C; cat = Cat.TOOLS;
        use = Use.NONE; slot = null; maxDurability = 0f; maxCharge = 0f; chargeType = ChargeType.NONE;
        actions = Collections.singleton("drop");
        props = Collections.emptyMap();
    }

    public boolean isDefined() { return defined; }
    /** Przedmiot z zapisu, ktorego definicji (moda) obecnie brak. */
    public boolean isMissing() { return missing; }

    /** Czy stos ma licznik do pokazania (ladunek lub wytrzymalosc). */
    public boolean hasMeter() { return maxCharge > 0f || maxDurability > 0f; }

    public boolean stackable() { return stackMax > 1; }
    /** Czy przedmiot mozna zalozyc (ma slot wyposazenia). */
    public boolean wearable() { return slot != null; }
    public boolean canDo(String action) { return actions.contains(action); }

    public double prop(String key, double def) {
        Double v = props.get(key);
        return v == null ? def : v;
    }
    public float propF(String key, float def) { return (float) prop(key, def); }
    public boolean flag(String key) { return prop(key, 0.0) != 0.0; }
    public Map<String, Double> properties() { return props; }

    /** Udzwig plecaka w kg (0 = nie jest plecakiem). */
    public float packCapacity() { return propF("packCapacityKg", 0f); }

    /** Nazwa wyswietlana: tekst z lokalizacji albo czytelna nazwa wyprowadzona z id. */
    public String nameText() {
        String t = Lang.opt(nameKey, null);
        return t != null ? t : humanize(id.path);
    }

    public String descText() {
        String t = Lang.opt(descKey, null);
        return t != null ? t : "";
    }

    static String humanize(String path) {
        String s = path.replace('_', ' ').replace('-', ' ');
        int sl = s.lastIndexOf('/');
        if (sl >= 0) s = s.substring(sl + 1);
        return s.isEmpty() ? path : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Override public String toString() { return id.toString(); }

    // ------------------------------------------------------------ przedmioty bazowe (uchwyty)
    public static final ItemType HELMET = ItemRegistry.core("helmet");
    public static final ItemType GOGGLES = ItemRegistry.core("goggles");
    public static final ItemType LIGHT_JACKET = ItemRegistry.core("light_jacket");
    public static final ItemType DOWN_JACKET = ItemRegistry.core("down_jacket");
    public static final ItemType GLOVES = ItemRegistry.core("gloves");
    public static final ItemType BOOTS = ItemRegistry.core("boots");
    public static final ItemType PACK_SMALL = ItemRegistry.core("pack_small");
    public static final ItemType PACK_LARGE = ItemRegistry.core("pack_large");
    public static final ItemType HARNESS = ItemRegistry.core("harness");
    public static final ItemType CRAMPONS = ItemRegistry.core("crampons");
    public static final ItemType ICE_AXE = ItemRegistry.core("ice_axe");
    public static final ItemType ROPE = ItemRegistry.core("rope");
    public static final ItemType ICE_SCREW = ItemRegistry.core("ice_screw");
    public static final ItemType OXYGEN_BOTTLE = ItemRegistry.core("oxygen_bottle");
    public static final ItemType O2_MASK = ItemRegistry.core("o2_mask");
    public static final ItemType FUEL = ItemRegistry.core("fuel");
    public static final ItemType WATER_BOTTLE = ItemRegistry.core("water_bottle");
    public static final ItemType TENT = ItemRegistry.core("tent");
    public static final ItemType STOVE = ItemRegistry.core("stove");
    public static final ItemType FIRST_AID = ItemRegistry.core("first_aid");
    public static final ItemType DEXAMETHASONE = ItemRegistry.core("dexamethasone");
    public static final ItemType DIAMOX = ItemRegistry.core("diamox");
    public static final ItemType ENERGY_BAR = ItemRegistry.core("energy_bar");
    public static final ItemType CHOCOLATE = ItemRegistry.core("chocolate");
    public static final ItemType DRIED_MEAL = ItemRegistry.core("dried_meal");

    static {
        ItemRegistry.loadBase();     // wypelnia uchwyty bazowe z data/summit/items/*.json
    }
}
