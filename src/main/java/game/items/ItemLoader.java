package game.items;

import game.util.Diagnostic;
import game.util.Json;
import game.util.ResourceId;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Wczytanie i walidacja definicji przedmiotu z JSON ({@code schemaVersion} 1, zob. docs/ITEM_FORMAT.md). Kazdy problem
 * jest raportowany jako {@link Diagnostic} z nazwa zrodla i pola; niepoprawna definicja (choc jeden blad) jest
 * odrzucana w calosci i nie psuje reszty gry. Ostrzezenia nie blokuja przedmiotu.
 * <p>
 * Wymagane pola: tylko {@code schemaVersion} i {@code id} (jak w 0.3.2). Pozostale maja wartosci domyslne,
 * ale jesli sa podane, musza miec poprawny typ i zakres.
 */
public final class ItemLoader {
    private ItemLoader() {}

    public static final int SCHEMA = 1;
    public static final Set<String> ACTIONS = new HashSet<>(Arrays.asList("use", "equip", "unequip", "drop", "inspect"));
    /** Wlasciwosci rozumiane przez gre. Inne sa zachowywane, ale ignorowane (ostrzezenie). */
    public static final Set<String> KNOWN_PROPS = new HashSet<>(Arrays.asList(
            "insulation", "impactMultiplier", "packCapacityKg", "harness", "iceAxe", "brakingMultiplier", "cramponsGrip",
            "iceScrew", "oxygenMask", "stove", "calories", "staminaBoost", "warmth", "fuelCost", "requiresStove",
            "wear.moving", "wear.ice", "wear.climbing", "wear.arresting", "wear.cold"));
    /** Pola najwyzszego poziomu opisane w docs/ITEM_FORMAT.md. Inne sa ignorowane z ostrzezeniem. */
    public static final Set<String> KNOWN_FIELDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "schemaVersion", "id", "legacyNames", "name", "description", "category", "weight", "maxStack", "maxDurability",
            "chargeType", "maxCharge", "chargeWeightKg", "equipmentSlot", "use", "color", "icon", "model", "actions", "properties")));

    /** Nazwa przedmiotu wg docs/ITEM_FORMAT.md: male litery, cyfry, '_' (ResourceId dopuszcza dodatkowo '-' i '.'). */
    private static final java.util.regex.Pattern DOC_ITEM_NAME = java.util.regex.Pattern.compile("[a-z0-9_]+");
    private static final java.util.regex.Pattern LEGACY_NAME = java.util.regex.Pattern.compile("[A-Z0-9_]{1,40}");
    private static final java.util.regex.Pattern PROP_NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,40}");
    private static final java.util.regex.Pattern COLOR = java.util.regex.Pattern.compile("#[0-9a-fA-F]{6}");

    public static final class Result {
        public ItemDefinition def;
        /** Wszystkie komunikaty w kolejnosci wykrycia. */
        public final List<Diagnostic> issues = new ArrayList<>();
        /** Widok tekstowy bledow ("zrodlo: pole: przyczyna") - zgodnosc z 0.3.2. */
        public final List<String> errors = new ArrayList<>();
        /** Widok tekstowy ostrzezen - zgodnosc z 0.3.2. */
        public final List<String> warnings = new ArrayList<>();
        public boolean ok() { return def != null && errors.isEmpty(); }

        void error(String source, String field, String reason) { add(Diagnostic.error(Diagnostic.Category.ITEM_VALIDATION, source, field, reason)); }
        void warning(String source, String field, String reason) { add(Diagnostic.warning(Diagnostic.Category.ITEM_VALIDATION, source, field, reason)); }

        void add(Diagnostic d) {
            issues.add(d);
            if (d.level == Diagnostic.Level.ERROR) errors.add(d.message());
            else if (d.level == Diagnostic.Level.WARNING) warnings.add(d.message());
        }
    }

    /**
     * @param json        tresc pliku
     * @param source      nazwa zrodla do komunikatow (plik)
     * @param owner       "summit" dla zasobow bazowych, "user" dla data/items albo id moda - przestrzen nazw przedmiotu MUSI sie zgadzac
     */
    public static Result parse(String json, String source, String owner) {
        Result r = new Result();
        Map<String, Object> root;
        try {
            root = Json.parseObject(json);
        } catch (Json.JsonException e) {
            r.error(source, "", "niepoprawny JSON: " + e.getMessage());
            return r;
        }
        Json.Obj o = new Json.Obj(root);

        for (String k : root.keySet())
            if (!KNOWN_FIELDS.contains(k)) r.warning(source, k, "nieznane pole (ignorowane; zob. docs/ITEM_FORMAT.md)");

        // ---- schemaVersion (wymagane)
        Object sv = root.get("schemaVersion");
        if (sv == null) r.error(source, "schemaVersion", "brak wymaganego pola");
        else if (!Json.isInt(sv)) r.error(source, "schemaVersion", "oczekiwano liczby calkowitej, jest " + Json.typeName(sv) + " (" + Json.text(sv) + ")");
        else {
            int schema = ((Number) sv).intValue();
            if (schema < 1) r.error(source, "schemaVersion", "niepoprawna wartosc " + schema + " (obslugiwana " + SCHEMA + ")");
            else if (schema > SCHEMA) r.error(source, "schemaVersion", "nieobslugiwana wersja schematu " + schema + " (obslugiwana " + SCHEMA + ")");
        }

        ItemDefinition d = new ItemDefinition();
        d.source = owner;

        // ---- id (wymagane)
        ResourceId id = null;
        Object idRaw = root.get("id");
        if (idRaw == null) r.error(source, "id", "brak wymaganego pola (oczekiwano \"przestrzen:nazwa\", np. \"" + owner + ":moj_przedmiot\")");
        else if (!(idRaw instanceof String)) r.error(source, "id", "oczekiwano tekstu, jest " + Json.typeName(idRaw));
        else {
            String idText = (String) idRaw;
            id = ResourceId.parse(idText, owner);
            if (id == null || idText.indexOf(':') < 0) {
                r.error(source, "id", "niepoprawny id \"" + idText + "\" (oczekiwano \"przestrzen:nazwa\", np. \"" + owner + ":moj_przedmiot\")");
                id = null;
            } else if (id.path.indexOf('/') >= 0) {
                r.error(source, "id", "id przedmiotu nie moze zawierac '/'");
                id = null;
            } else if (!id.namespace.equals(owner)) {
                r.error(source, "id", "przestrzen nazw \"" + id.namespace + "\" nie nalezy do zrodla \"" + owner + "\"");
                id = null;
            } else if (!DOC_ITEM_NAME.matcher(id.path).matches()) {
                r.warning(source, "id", "nazwa \"" + id.path + "\" zawiera znaki spoza [a-z0-9_] wymaganych przez docs/ITEM_FORMAT.md");
            }
        }
        d.id = id;

        // ---- legacyNames (opcjonalne, tylko dla summit)
        d.legacyNames = new ArrayList<>();
        if (o.has("legacyNames")) {
            Object ln = o.raw("legacyNames");
            if (!(ln instanceof List)) r.error(source, "legacyNames", "oczekiwano tablicy tekstow, jest " + Json.typeName(ln));
            else {
                for (Object l : (List<?>) ln) {
                    if (l instanceof String && LEGACY_NAME.matcher((String) l).matches()) {
                        if (!d.legacyNames.contains(l)) d.legacyNames.add((String) l);
                    } else r.warning(source, "legacyNames", "pominieto niepoprawna nazwe " + Json.text(l) + " (oczekiwano A-Z, 0-9, _)");
                }
                if (!d.legacyNames.isEmpty() && !"summit".equals(owner))
                    r.warning(source, "legacyNames", "nazwy legacy dzialaja tylko dla przedmiotow summit: (ignorowane)");
            }
        }

        // ---- teksty
        String base = id == null ? "item.unknown" : "item." + id.namespace + "." + id.path;
        d.nameKey = str(o, "name", base + ".name", source, r);
        d.descKey = str(o, "description", base + ".desc", source, r);
        if (d.nameKey.length() > 100) r.error(source, "name", "klucz tekstu za dlugi (max 100 znakow)");
        if (d.descKey.length() > 100) r.error(source, "description", "klucz tekstu za dlugi (max 100 znakow)");

        // ---- kategoria
        String cat = str(o, "category", "tools", source, r);
        d.category = enumOf(ItemType.Cat.class, cat);
        if (d.category == null) {
            r.error(source, "category", "nieznana kategoria \"" + cat + "\" (dozwolone: " + names(ItemType.Cat.class) + ")");
            d.category = ItemType.Cat.TOOLS;
        }

        // ---- liczby
        d.weight = num(o, "weight", 0f, 0f, 1000f, source, r);
        if (o.has("maxStack") && !Json.isInt(o.raw("maxStack")) && o.raw("maxStack") instanceof Number)
            r.error(source, "maxStack", "oczekiwano liczby calkowitej, jest " + o.raw("maxStack"));
        d.maxStack = (int) num(o, "maxStack", 1f, 1f, 999f, source, r);
        d.maxDurability = num(o, "maxDurability", 0f, 0f, 100000f, source, r);
        d.maxCharge = num(o, "maxCharge", 0f, 0f, 100000f, source, r);
        d.chargeWeightKg = num(o, "chargeWeightKg", 0f, 0f, 100f, source, r);

        // ---- ladunek
        String ct = str(o, "chargeType", "none", source, r);
        d.chargeType = ChargeType.parse(ct);
        if (d.chargeType == null) {
            r.error(source, "chargeType", "nieznany typ ladunku \"" + ct + "\" (dozwolone: " + names(ChargeType.class) + ")");
            d.chargeType = ChargeType.NONE;
        }
        if (d.chargeType != ChargeType.NONE && d.maxCharge <= 0f) r.error(source, "maxCharge", "chargeType " + ct + " wymaga maxCharge > 0");
        if (d.chargeType == ChargeType.NONE && d.maxCharge > 0f) r.warning(source, "maxCharge", "ignorowane przy chargeType none");
        if (d.chargeType == ChargeType.NONE) d.maxCharge = 0f;

        // ---- slot i uzycie
        if (o.has("equipmentSlot")) {
            String sl = str(o, "equipmentSlot", null, source, r);
            if (sl != null) {
                d.slot = enumOf(ItemType.Slot.class, sl);
                if (d.slot == null) r.error(source, "equipmentSlot", "nieznany slot \"" + sl + "\" (dozwolone: " + names(ItemType.Slot.class) + ")");
            }
        }
        String use = str(o, "use", "none", source, r);
        d.use = enumOf(ItemType.Use.class, use);
        if (d.use == null) {
            r.error(source, "use", "nieznane uzycie \"" + use + "\" (dozwolone: " + names(ItemType.Use.class) + ")");
            d.use = ItemType.Use.NONE;
        }

        if (d.maxStack > 1 && (d.maxDurability > 0f || d.maxCharge > 0f || d.slot != null))
            r.error(source, "maxStack", "przedmiot stackowalny (maxStack > 1) nie moze miec wytrzymalosci, ladunku ani slotu wyposazenia");

        // ---- wyglad i odwolania do zasobow
        String colorText = str(o, "color", "#B0B8C0", source, r);
        if (COLOR.matcher(colorText).matches()) d.color = 0xFF000000 | Integer.parseInt(colorText.substring(1), 16);
        else { r.error(source, "color", "niepoprawny kolor \"" + colorText + "\" (oczekiwano #RRGGBB)"); d.color = 0xFFB0B8C0; }

        if (o.has("icon")) {
            String iconText = str(o, "icon", null, source, r);
            if (iconText != null) {
                d.icon = ResourceId.parse(iconText, owner);
                if (d.icon == null) r.error(source, "icon", "niepoprawny identyfikator zasobu \"" + iconText + "\" (oczekiwano ns:sciezka.png)");
                else if (!d.icon.path.endsWith(".png")) r.warning(source, "icon", "ikona powinna byc plikiem .png (" + d.icon + ")");
            }
        }
        if (o.has("model")) {
            String modelText = str(o, "model", null, source, r);
            if (modelText != null) {
                d.model = ResourceId.parse(modelText, owner);
                if (d.model == null) r.error(source, "model", "niepoprawny identyfikator zasobu \"" + modelText + "\"");
                else r.warning(source, "model", "pole zarezerwowane - w 0.3.2 modele 3D nie sa uzywane (oczekiwano null)");
            }
        }

        // ---- akcje
        if (o.has("actions")) {
            Object acts = o.raw("actions");
            if (!(acts instanceof List)) r.error(source, "actions", "oczekiwano tablicy tekstow, jest " + Json.typeName(acts));
            else {
                for (Object a : (List<?>) acts) {
                    if (a instanceof String && ACTIONS.contains(a)) {
                        if (!d.actions.add((String) a)) r.warning(source, "actions", "powtorzona akcja \"" + a + "\"");
                    } else r.error(source, "actions", "nieznana akcja " + Json.text(a) + " (dozwolone: " + ACTIONS + ")");
                }
                if (d.actions.isEmpty() && ((List<?>) acts).isEmpty()) r.warning(source, "actions", "pusta lista akcji - przedmiotu nie da sie nawet upuscic");
                if (d.slot == null && (d.actions.contains("equip") || d.actions.contains("unequip")))
                    r.warning(source, "actions", "akcja equip/unequip bez equipmentSlot");
                if (d.slot != null && !d.actions.contains("equip")) r.warning(source, "actions", "przedmiot ma equipmentSlot, ale brak akcji equip");
                if (d.use == ItemType.Use.NONE && d.actions.contains("use")) r.warning(source, "actions", "akcja use przy use = none");
                if (d.use != ItemType.Use.NONE && !d.actions.contains("use")) r.warning(source, "actions", "use = " + use + ", ale brak akcji use");
            }
        } else {
            d.actions.add("drop");
            if (d.slot != null) { d.actions.add("equip"); d.actions.add("unequip"); }
            if (d.use != ItemType.Use.NONE) d.actions.add("use");
        }

        // ---- wlasciwosci
        if (o.has("properties")) {
            Object props = o.raw("properties");
            if (props instanceof Map) flatten("", o.obj("properties").m, d, source, r, 0);
            else r.error(source, "properties", "oczekiwano obiektu, jest " + Json.typeName(props));
        }
        r.def = d;
        return r;
    }

    private static void flatten(String prefix, Map<String, Object> m, ItemDefinition d, String source, Result r, int depth) {
        if (depth > 3) { r.error(source, "properties", "zagniezdzone zbyt gleboko (max 3 poziomy)"); return; }
        for (Map.Entry<String, Object> e : m.entrySet()) {
            String k = prefix + e.getKey();
            Object v = e.getValue();
            String field = "properties." + k;
            if (!PROP_NAME.matcher(e.getKey()).matches()) { r.error(source, field, "zla nazwa wlasciwosci (A-Z, a-z, 0-9, _; max 40 znakow)"); continue; }
            if (v instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> mm = (Map<String, Object>) v;
                flatten(k + ".", mm, d, source, r, depth + 1);
            } else if (v instanceof Boolean) put(d, k, ((Boolean) v) ? 1.0 : 0.0, source, r);
            else if (v instanceof Number) {
                double x = ((Number) v).doubleValue();
                if (Double.isNaN(x) || Double.isInfinite(x) || Math.abs(x) > 1e6) r.error(source, field, "wartosc poza zakresem -1e6..1e6 (" + x + ")");
                else put(d, k, x, source, r);
            } else r.error(source, field, "oczekiwano liczby lub boolean, jest " + Json.typeName(v));
        }
    }

    private static void put(ItemDefinition d, String k, double v, String source, Result r) {
        d.props.put(k, v);
        if (!KNOWN_PROPS.contains(k)) {
            d.ignoredProps.add(k);
            r.warning(source, "properties." + k, "wlasciwosc nie jest obslugiwana przez gre (zachowana, ale ignorowana)");
        }
    }

    /** Pole tekstowe: brak/null = wartosc domyslna, zly typ = blad i wartosc domyslna. */
    private static String str(Json.Obj o, String k, String def, String source, Result r) {
        Object v = o.raw(k);
        if (v == null) return def;
        if (v instanceof String) return (String) v;
        r.error(source, k, "oczekiwano tekstu, jest " + Json.typeName(v));
        return def;
    }

    private static float num(Json.Obj o, String k, float def, float lo, float hi, String source, Result r) {
        if (!o.has(k)) return def;
        Object raw = o.raw(k);
        if (!(raw instanceof Number)) { r.error(source, k, "oczekiwano liczby, jest " + Json.typeName(raw)); return def; }
        double v = ((Number) raw).doubleValue();
        if (Double.isNaN(v) || Double.isInfinite(v) || v < lo || v > hi) {
            r.error(source, k, "wartosc " + v + " poza zakresem " + lo + ".." + hi);
            return def;
        }
        return (float) v;
    }

    private static <E extends Enum<E>> E enumOf(Class<E> c, String s) {
        if (s == null) return null;
        for (E e : c.getEnumConstants()) if (e.name().equals(s.toUpperCase(Locale.ROOT))) return e;
        return null;
    }

    private static <E extends Enum<E>> String names(Class<E> c) {
        StringBuilder sb = new StringBuilder();
        for (E e : c.getEnumConstants()) { if (sb.length() > 0) sb.append(' '); sb.append(e.name().toLowerCase(Locale.ROOT)); }
        return sb.toString();
    }
}
