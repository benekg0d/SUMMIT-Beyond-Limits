package game;

import game.items.ItemRegistry;
import game.items.ItemType;
import game.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Przedmioty upuszczone w terenie (0.3.2). Sa czescia stanu gry (zapisywane w dropped_items.json), a nie
 * siatki chunka - nie znikaja po opuszczeniu chunka. Widoczne sa jako skrzynki-znaczniki (dynamiczne struktury
 * swiata), wiec renderowane tylko w zasiegu wczytanych chunkow (limit odleglosci = zasieg widzenia).
 * Limit liczby przedmiotow chroni wydajnosc: po jego osiagnieciu upuszczenie jest odmowione (nic nie ginie).
 */
public final class DroppedItems {
    public static final int MAX_ITEMS = 2000;
    public static final float PICKUP_RADIUS = 2.6f;

    public static final class Item {
        public final long id;
        public final Stack stack;
        public final float x, z;
        EverestRegion.Structure structure;

        Item(long id, Stack stack, float x, float z) {
            this.id = id;
            this.stack = stack;
            this.x = x;
            this.z = z;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private long nextId = 1;
    private World world;

    public int size() { return items.size(); }
    public List<Item> all() { return items; }

    /** Powiazuje z swiatem i tworzy znaczniki (po wczytaniu zapisu / starcie sesji). */
    public void attach(World w) {
        this.world = w;
        for (Item it : items) addMarker(it);
    }

    /** Upuszcza stos w punkcie. Zwraca false, gdy osiagnieto limit (stos pozostaje u wywolujacego). */
    public boolean drop(Stack s, float x, float z) {
        if (s == null || s.count <= 0 || items.size() >= MAX_ITEMS) return false;
        Item it = new Item(nextId++, s, x, z);
        items.add(it);
        addMarker(it);
        return true;
    }

    private void addMarker(Item it) {
        if (world == null) return;
        int color = it.stack.type.color;
        it.structure = new EverestRegion.Structure(EverestRegion.Structure.ITEM, it.x, it.z,
                (it.id * 0.7f) % 6.28f, 0.5f, 0.6f, 0, color);
        world.addDynamicStructure(it.structure);
    }

    public Item nearest(float x, float z, float r) {
        Item best = null;
        float bd = r * r;
        for (Item it : items) {
            float d = (it.x - x) * (it.x - x) + (it.z - z) * (it.z - z);
            if (d <= bd) { bd = d; best = it; }
        }
        return best;
    }

    /** Podnosi do ekwipunku (wszystko albo nic). Zwraca true, gdy przedmiot zostal podniesiony. */
    public boolean pickup(Item it, Inventory into) {
        if (it == null || !items.contains(it)) return false;
        if (!into.add(it.stack)) return false;
        remove(it);
        return true;
    }

    private void remove(Item it) {
        items.remove(it);
        if (world != null && it.structure != null) world.removeDynamicStructure(it.structure);
        it.structure = null;
    }

    public void clear() {
        for (Item it : new ArrayList<>(items)) remove(it);
    }

    // ------------------------------------------------------------ zapis

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", 1);
        List<Object> l = new ArrayList<>();
        for (Item it : items) {
            Stack s = it.stack;
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("id", it.id);
            e.put("uid", s.uid);
            e.put("item", s.type.id.toString());
            e.put("count", s.count);
            if (s.type.maxCharge > 0f) e.put("charge", s.charge);
            if (s.type.maxDurability > 0f) e.put("durability", s.durability);
            e.put("x", it.x);
            e.put("z", it.z);
            l.add(e);
        }
        m.put("items", l);
        return m;
    }

    /** Wczytuje liste (przedmioty z niezaladowanych modow zostaja jako "nieznane"). Zwraca ostrzezenia. */
    public List<String> fromJson(Json.Obj o) {
        clear();
        List<String> warn = new ArrayList<>();
        for (Object x : o.list("items")) {
            if (items.size() >= MAX_ITEMS) { warn.add("dropped_items: przekroczono limit " + MAX_ITEMS); break; }
            Json.Obj e = new Json.Obj(x);
            String id = e.str("item", null);
            float px = e.flt("x", Float.NaN), pz = e.flt("z", Float.NaN);
            if (id == null || Float.isNaN(px) || Float.isNaN(pz) || Float.isInfinite(px) || Float.isInfinite(pz)) { warn.add("dropped_items: pominieto wpis"); continue; }
            ItemType t = ItemRegistry.byName(id);
            if (t == null) t = ItemRegistry.getOrMissing(id);
            if (t == null) { warn.add("dropped_items: zly id " + id); continue; }
            Stack s = new Stack(t, Math.max(1, e.integer("count", 1)), e.flt("charge", t.maxCharge), e.flt("durability", t.maxDurability));
            s.sanitize();
            long uid = e.lng("uid", 0);
            if (uid > 0) s.uid = uid;
            Stack.reserveUids(s.uid);
            long iid = e.lng("id", nextId);
            Item it = new Item(iid, s, px, pz);
            nextId = Math.max(nextId, iid + 1);
            items.add(it);
        }
        if (world != null) for (Item it : items) addMarker(it);
        return warn;
    }
}
