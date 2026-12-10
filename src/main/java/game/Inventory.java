package game;

import game.items.ChargeType;
import game.items.ItemRegistry;
import game.items.ItemType;
import game.util.Json;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Siatka przedmiotow (plecak, depozyt obozu, depozyt namiotu). Plecak gracza ma limit masy (udzwig plecaka),
 * depozyty sa bez limitu masy. Przedmioty stackowalne lacza sie w stosy; sprzet i naczynia z ladunkiem
 * zajmuja po jednym slocie.
 * <p>0.3.2: wszystkie operacje przenoszenia sa "bezpieczne" - przy niepowodzeniu nic nie ginie ani nie
 * duplikuje sie, liczby sa zawsze w zakresie (brak NaN/ujemnych/ponad stackMax), kazdy stos ma uid.
 */
public final class Inventory {
    private final Stack[] slots;
    private float capacityKg = Float.MAX_VALUE;

    public Inventory(int size) {
        slots = new Stack[size];
    }

    public int size() { return slots.length; }
    public Stack get(int i) { return i < 0 || i >= slots.length ? null : slots[i]; }
    public void set(int i, Stack s) { if (i >= 0 && i < slots.length) slots[i] = s; }
    public float getCapacityKg() { return capacityKg; }
    public void setCapacityKg(float kg) { capacityKg = Float.isNaN(kg) ? 0f : Math.max(0f, kg); }

    public float weightKg() {
        float w = 0f;
        for (Stack s : slots) if (s != null) w += s.weight();
        return w;
    }

    /** Ile sztuk tego typu zmiesci sie jeszcze wg masy (do limitu). */
    public int fitsByWeight(ItemType t, float charge, int want) {
        if (capacityKg == Float.MAX_VALUE) return want;
        float unit = new Stack(t, 1, charge).weight();
        float room = capacityKg - weightKg();
        if (unit <= 0f) return want;
        return Math.max(0, Math.min(want, (int) Math.floor(room / unit + 1e-4f)));
    }

    // ------------------------------------------------------------ dodawanie

    /** Dodaje przedmioty. Zwraca liczbe sztuk, ktorych NIE udalo sie dodac (brak miejsca lub udzwigu). */
    public int add(ItemType t, int count, float meter) {
        if (count <= 0) return 0;
        int left = Math.min(count, fitsByWeight(t, meter, count));
        int notAdded = count - left;
        left = fill(t, left, meter, -1f);
        return notAdded + left;
    }

    /** Wklada {@code n} sztuk (z licznikami) do stosow/wolnych slotow; zwraca liczbe, ktora sie NIE zmiescila. */
    private int fill(ItemType t, int n, float meter, float durability) {
        int left = n;
        if (t.stackable()) {
            for (int i = 0; i < slots.length && left > 0; i++) {
                Stack s = slots[i];
                if (s != null && s.type == t && s.count < t.stackMax) {
                    int k = Math.min(left, t.stackMax - s.count);
                    s.count += k;
                    left -= k;
                }
            }
        }
        for (int i = 0; i < slots.length && left > 0; i++) {
            if (slots[i] != null) continue;
            int k = t.stackable() ? Math.min(left, t.stackMax) : 1;
            slots[i] = durability >= 0f ? new Stack(t, k, t.chargeType != ChargeType.NONE ? meter : 0f, durability) : new Stack(t, k, meter);
            left -= k;
        }
        return left;
    }

    /**
     * Dodaje caly stos z zachowaniem ladunku i wytrzymalosci (wszystko albo nic).
     * Zwraca true, gdy sie zmiescil w calosci; wtedy {@code s} jest "zuzyty" (nie wkladac go ponownie gdzie indziej).
     */
    public boolean add(Stack s) {
        if (s == null || s.count <= 0) return true;
        if (!canFit(s)) return false;
        float unitW = s.type.weight + s.type.chargeWeightKg * s.charge;
        if (!s.type.stackable() || s.type.chargeType != ChargeType.NONE) {
            // pojedyncze egzemplarze: zachowujemy uid i obiekt stosu
            if (s.count == 1 || !s.type.stackable()) {
                for (int i = 0; i < slots.length; i++) if (slots[i] == null) { slots[i] = s; return true; }
                return false;
            }
        }
        int left = s.count;
        if (s.type.stackable()) {
            for (int i = 0; i < slots.length && left > 0; i++) {
                Stack d = slots[i];
                if (d != null && d.type == s.type && d.count < s.type.stackMax) {
                    int k = Math.min(left, s.type.stackMax - d.count);
                    d.count += k;
                    left -= k;
                }
            }
        }
        for (int i = 0; i < slots.length && left > 0; i++) {
            if (slots[i] != null) continue;
            if (left == s.count) { slots[i] = s; int k = Math.min(left, s.type.stackMax); s.count = k; left -= k; }
            else { int k = Math.min(left, s.type.stackMax); slots[i] = new Stack(s.type, k, s.charge, s.durability); left -= k; }
        }
        return left == 0 && unitW >= 0f;
    }

    /** Czy caly stos zmiesci sie (sloty + udzwig), bez modyfikowania ekwipunku. */
    public boolean canFit(Stack s) {
        if (s == null || s.count <= 0) return true;
        if (capacityKg != Float.MAX_VALUE && weightKg() + s.weight() > capacityKg + 1e-4f) return false;
        int left = s.count;
        if (s.type.stackable()) {
            for (Stack d : slots) if (d != null && d.type == s.type && d.count < s.type.stackMax) left -= s.type.stackMax - d.count;
        }
        if (left <= 0) return true;
        int free = 0;
        for (Stack d : slots) if (d == null) free++;
        int perSlot = s.type.stackable() ? s.type.stackMax : 1;
        return (long) free * perSlot >= left;
    }

    public boolean hasFreeSlot() {
        for (Stack s : slots) if (s == null) return true;
        return false;
    }

    // ------------------------------------------------------------ zapytania

    public int count(ItemType t) {
        int n = 0;
        for (Stack s : slots) if (s != null && s.type == t) n += s.count;
        return n;
    }

    /** Liczba sztuk przedmiotow z wlasciwoscia (np. "stove", "oxygenMask", "iceScrew"). */
    public int countFlag(String flag) {
        int n = 0;
        for (Stack s : slots) if (s != null && s.type.flag(flag)) n += s.count;
        return n;
    }

    public boolean hasFlag(String flag) { return countFlag(flag) > 0; }

    public float totalCharge(ItemType t) {
        float c = 0f;
        for (Stack s : slots) if (s != null && s.type == t) c += s.charge;
        return c;
    }

    public float totalCharge(ChargeType ct) {
        float c = 0f;
        for (Stack s : slots) if (s != null && s.type.chargeType == ct) c += s.charge;
        return c;
    }

    public int count(ChargeType ct) {
        int n = 0;
        for (Stack s : slots) if (s != null && s.type.chargeType == ct) n += s.count;
        return n;
    }

    /** Pierwszy stos danego typu z licznikiem &gt; min (albo dowolny, gdy min &lt; 0). */
    public Stack find(ItemType t, float minCharge) {
        for (Stack s : slots) {
            if (s != null && s.type == t && (minCharge < 0f || s.meter() > minCharge)) return s;
        }
        return null;
    }

    public Stack findFlag(String flag) {
        for (Stack s : slots) if (s != null && s.type.flag(flag)) return s;
        return null;
    }

    /** Stos o najwiekszym ladunku (np. najpelniejsza butelka). */
    public Stack findFullest(ItemType t) {
        Stack best = null;
        for (Stack s : slots) if (s != null && s.type == t && (best == null || s.charge > best.charge)) best = s;
        return best;
    }

    /** Stos o najmniejszym dodatnim ladunku (zuzywamy najpierw napoczete). */
    public Stack findLeastCharged(ItemType t) {
        Stack best = null;
        for (Stack s : slots) {
            if (s != null && s.type == t && s.charge > 0f && (best == null || s.charge < best.charge)) best = s;
        }
        return best;
    }

    public Stack findLeastCharged(ChargeType ct) {
        Stack best = null;
        for (Stack s : slots) {
            if (s != null && s.type.chargeType == ct && s.charge > 0f && (best == null || s.charge < best.charge)) best = s;
        }
        return best;
    }

    public Stack findWithCharge(ChargeType ct) {
        for (Stack s : slots) if (s != null && s.type.chargeType == ct && s.charge > 0f) return s;
        return null;
    }

    // ------------------------------------------------------------ usuwanie / zuzycie

    /** Zdejmuje jedna sztuke ze stosu w slocie (usuwa stos, gdy pusty). */
    public Stack takeOne(int i) {
        Stack s = get(i);
        if (s == null) return null;
        if (s.count <= 1) { slots[i] = null; return s; }
        Stack one = new Stack(s.type, 1, s.charge, s.durability);
        s.count--;
        return one;
    }

    public Stack takeAll(int i) {
        Stack s = get(i);
        if (i >= 0 && i < slots.length) slots[i] = null;
        return s;
    }

    public void removeOne(ItemType t) {
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null && slots[i].type == t) { takeOne(i); return; }
        }
    }

    public void removeOneFlag(String flag) {
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null && slots[i].type.flag(flag)) { takeOne(i); return; }
        }
    }

    /** Zuzywa "ladunek" (paliwo itd.) z kolejnych stosow; zwraca ile faktycznie zuzyto. */
    public float drain(ItemType t, float amount) {
        float left = amount;
        for (Stack s : slots) {
            if (s == null || s.type != t || left <= 0f) continue;
            float n = Math.min(left, s.charge);
            s.charge -= n;
            left -= n;
        }
        return amount - left;
    }

    public float drain(ChargeType ct, float amount) {
        float left = amount;
        for (Stack s : slots) {
            if (s == null || s.type.chargeType != ct || left <= 0f) continue;
            float n = Math.min(left, s.charge);
            s.charge -= n;
            left -= n;
        }
        return amount - left;
    }

    public List<Stack> all() {
        List<Stack> l = new ArrayList<>();
        for (Stack s : slots) if (s != null) l.add(s);
        return l;
    }

    public void clear() { java.util.Arrays.fill(slots, null); }

    // ------------------------------------------------------------ przenoszenie i porzadkowanie

    /**
     * Przeniesienie w obrebie ekwipunku (przeciaganie): puste miejsce - przenosi, ten sam typ - scala,
     * inny - zamienia miejscami. Zwraca true, gdy cos sie zmienilo.
     */
    public boolean move(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= slots.length || to >= slots.length) return false;
        Stack a = slots[from], b = slots[to];
        if (a == null) return false;
        if (b == null) { slots[to] = a; slots[from] = null; return true; }
        if (merge(from, to)) return true;
        slots[to] = a;
        slots[from] = b;
        return true;
    }

    /** Scala stos {@code from} w {@code to} (ten sam typ, stackowalny). Reszta zostaje w {@code from}. */
    public boolean merge(int from, int to) {
        Stack a = get(from), b = get(to);
        if (from == to || !canStack(a, b)) return false;
        int room = a.type.stackMax - b.count;
        if (room <= 0) return false;
        int k = Math.min(room, a.count);
        b.count += k;
        a.count -= k;
        if (a.count <= 0) slots[from] = null;
        return true;
    }

    /** Dzieli stos: {@code n} sztuk trafia do pierwszego wolnego slotu. Zwraca indeks nowego slotu albo -1. */
    public int split(int i, int n) {
        Stack s = get(i);
        if (s == null || n <= 0 || n >= s.count) return -1;
        int free = -1;
        for (int k = 0; k < slots.length; k++) if (slots[k] == null) { free = k; break; }
        if (free < 0) return -1;
        Stack part = s.splitOff(n);
        if (part == null) return -1;
        slots[free] = part;
        return free;
    }

    /**
     * Szybki transfer calego stosu z {@code src[i]} do {@code dst} (z limitem udzwigu i miejsca dst).
     * Wszystko albo nic: przy niepowodzeniu stos zostaje w zrodle. Zwraca true, gdy przeniesiono.
     */
    public static boolean transfer(Inventory src, int i, Inventory dst) {
        Stack s = src.get(i);
        if (s == null || src == dst) return false;
        if (!dst.canFit(s)) return false;
        src.slots[i] = null;
        if (!dst.add(s)) { src.slots[i] = s; return false; }   // nie powinno sie zdarzyc po canFit - zabezpieczenie przed utrata
        return true;
    }

    /** Czy dwa stosy mozna polaczyc w jeden (ten sam typ, stackowalny, ten sam ladunek i wytrzymalosc). */
    public static boolean canStack(Stack a, Stack b) {
        if (a == null || b == null || a.type != b.type || !a.type.stackable()) return false;
        return Math.abs(a.charge - b.charge) < 1e-4f && Math.abs(a.durability - b.durability) < 1e-4f;
    }

    /**
     * Przeniesienie (przeciagnij i upusc, 0.3.4) stosu {@code src[i]} na KONKRETNY slot {@code dst[j]} - takze
     * miedzy ekwipunkami (plecak, depozyt). Zasady:
     * <ul>
     * <li>pusty slot docelowy: przenosi caly stos; gdy nie miesci sie wg udzwigu, a jest stackowalny - tyle sztuk, ile wejdzie,</li>
     * <li>ten sam przedmiot: dopelnia stos (limit stosu i udzwigu), reszta zostaje w zrodle,</li>
     * <li>inny przedmiot: zamiana miejscami, o ile udzwig obu stron na to pozwala.</li>
     * </ul>
     * Nic nie ginie i nie powiela sie; przy odmowie oba ekwipunki zostaja bez zmian. Zwraca liczbe przeniesionych
     * sztuk (zamiana = cala liczba sztuk zrodla), 0 przy odmowie.
     */
    public static int transferTo(Inventory src, int i, Inventory dst, int j) {
        Stack s = src.get(i);
        if (s == null || j < 0 || j >= dst.slots.length) return 0;
        if (src == dst) {
            if (i == j) return 0;
            Stack d0 = dst.slots[j];
            if (canStack(s, d0)) {
                int room = s.type.stackMax - d0.count;
                if (room <= 0) return 0;
                int k = Math.min(room, s.count);
                d0.count += k;
                s.count -= k;
                if (s.count <= 0) src.slots[i] = null;
                return k;
            }
            src.slots[j] = s;                   // przesuniecie albo zamiana (masa sie nie zmienia)
            src.slots[i] = d0;
            return s.count;
        }
        Stack d = dst.slots[j];
        if (d == null) {
            int n = s.count;
            if (!dst.weightAllows(s.weight())) {
                if (!s.type.stackable() || s.type.chargeType != ChargeType.NONE) return 0;
                n = dst.fitsByWeight(s.type, s.charge, s.count);
                if (n <= 0) return 0;
            }
            if (n == s.count) { src.slots[i] = null; dst.slots[j] = s; return n; }
            Stack part = s.splitOff(n);
            if (part == null) return 0;
            dst.slots[j] = part;
            return n;
        }
        if (canStack(s, d)) {
            int room = s.type.stackMax - d.count;
            int k = Math.min(Math.min(room, s.count), dst.fitsByWeight(s.type, s.charge, s.count));
            if (k <= 0) return 0;
            d.count += k;
            s.count -= k;
            if (s.count <= 0) src.slots[i] = null;
            return k;
        }
        if (d.type == s.type && s.type.stackable()) return 0;                  // pelny stos tego samego typu
        // zamiana: sprawdz udzwig po obu stronach
        float sw = s.weight(), dw = d.weight();
        if (dst.capacityKg != Float.MAX_VALUE && dst.weightKg() - dw + sw > dst.capacityKg + 1e-4f && sw > dw) return 0;
        if (src.capacityKg != Float.MAX_VALUE && src.weightKg() - sw + dw > src.capacityKg + 1e-4f && dw > sw) return 0;
        src.slots[i] = d;
        dst.slots[j] = s;
        return s.count;
    }

    /** Czy dodatkowe {@code kg} zmieszcza sie w limicie udzwigu. */
    public boolean weightAllows(float kg) {
        return capacityKg == Float.MAX_VALUE || weightKg() + kg <= capacityKg + 1e-4f;
    }

    /** Indeks pierwszego wolnego slotu albo -1. */
    public int firstFree() {
        for (int k = 0; k < slots.length; k++) if (slots[k] == null) return k;
        return -1;
    }

    /** Porzadkuje ekwipunek: kategoria, potem nazwa, potem uid; scala niepelne stosy. */
    public void sort() {
        // najpierw scal stosy tego samego typu
        for (int i = 0; i < slots.length; i++) {
            for (int j = i + 1; j < slots.length; j++) {
                if (canStack(slots[i], slots[j])) merge(j, i);
            }
        }
        List<Stack> l = all();
        l.sort(Comparator.<Stack, Integer>comparing(s -> s.type.cat.ordinal())
                .thenComparing(s -> s.type.id.toString())
                .thenComparing(s -> -s.count)
                .thenComparingLong(s -> s.uid));
        clear();
        for (int i = 0; i < l.size(); i++) slots[i] = l.get(i);
    }

    /** Czy stos w slocie przechodzi filtr kategorii (null = wszystko). */
    public static boolean matches(Stack s, ItemType.Cat filter) {
        return s != null && (filter == null || s.type.cat == filter);
    }

    // ------------------------------------------------------------ walidacja

    /**
     * Naprawia dane (NaN, ujemne, ponad stackMax, zduplikowane uid) i zwraca opisy napraw.
     * Wywolywane po wczytaniu zapisu - zepsuty plik nie moze zepsuc gry.
     */
    public List<String> validate() {
        List<String> fixes = new ArrayList<>();
        Set<Long> uids = new HashSet<>();
        for (int i = 0; i < slots.length; i++) {
            Stack s = slots[i];
            if (s == null) continue;
            if (s.sanitize()) fixes.add("slot " + i + ": naprawiono wartosci " + s.type);
            if (!uids.add(s.uid)) {
                s.uid = Stack.nextUid();
                Stack.reserveUids(s.uid);
                uids.add(s.uid);
                fixes.add("slot " + i + ": zduplikowany uid, nadano nowy");
            }
        }
        return fixes;
    }

    /** Kanoniczny tekst zawartosci (id, liczba, liczniki; bez uid) - do porownan i diagnostyki. */
    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < slots.length; i++) {
            Stack s = slots[i];
            if (s == null) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(i).append('|').append(s.type.id).append('|').append(s.count).append('|').append(s.charge).append('|').append(s.durability);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ zapis JSON

    public List<Object> toJson() {
        List<Object> l = new ArrayList<>();
        for (int i = 0; i < slots.length; i++) {
            Stack s = slots[i];
            if (s == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("slot", i);
            m.put("uid", s.uid);
            m.put("item", s.type.id.toString());
            m.put("count", s.count);
            if (s.type.maxCharge > 0f) m.put("charge", s.charge);
            if (s.type.maxDurability > 0f) m.put("durability", s.durability);
            l.add(m);
        }
        return l;
    }

    /** Wczytuje sloty z JSON; nieznane przedmioty (np. z wylaczonego moda) zostaja jako "nieznane" z zachowanym id. */
    public List<String> fromJson(List<Object> list) {
        clear();
        List<String> problems = new ArrayList<>();
        for (Object o : list) {
            Json.Obj e = new Json.Obj(o);
            int i = e.integer("slot", -1);
            String id = e.str("item", null);
            if (i < 0 || i >= slots.length || slots[i] != null || id == null) { problems.add("pominieto wpis ekwipunku: " + e.m); continue; }
            ItemType t = ItemRegistry.byName(id);
            if (t == null) t = ItemRegistry.getOrMissing(id);
            if (t == null) { problems.add("niepoprawny id przedmiotu: " + id); continue; }
            Stack s = new Stack(t, Math.max(1, e.integer("count", 1)), e.flt("charge", t.maxCharge), e.flt("durability", t.maxDurability));
            long uid = e.lng("uid", 0);
            if (uid > 0) s.uid = uid;
            Stack.reserveUids(s.uid);
            slots[i] = s;
        }
        problems.addAll(validate());
        return problems;
    }

    // ------------------------------------------------------------ zapis starszy (0.3.1) - tylko do migracji

    /** Format 0.3.1: "i:TYP:liczba:ladunek;..." ({@code TYP} = stara nazwa enuma). */
    public void decodeLegacy(String text) {
        clear();
        if (text == null || text.isEmpty()) return;
        for (String part : text.split(";")) {
            String[] f = part.split(":");
            if (f.length < 4) continue;
            try {
                int i = Integer.parseInt(f[0]);
                ItemType t = ItemRegistry.byName(f[1]);
                if (t == null) t = ItemRegistry.getOrMissing("summit:" + f[1].toLowerCase());
                if (t == null || i < 0 || i >= slots.length) continue;
                slots[i] = new Stack(t, Math.max(1, Integer.parseInt(f[2])), Float.parseFloat(f[3]));
            } catch (NumberFormatException ignored) {
                // uszkodzony wpis - pomijamy
            }
        }
        validate();
    }
}
