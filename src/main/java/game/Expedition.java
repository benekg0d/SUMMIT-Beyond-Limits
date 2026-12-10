package game;

import game.items.ChargeType;
import game.items.ItemRegistry;
import game.items.ItemType;
import game.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Random;

/**
 * Stan wyprawy (0.3.1): plecak i wyposazenie gracza, szybki dostep, butle tlenowe, paliwo i kuchenka, namioty,
 * depozyty obozow oraz liny z sruba lodowymi stawiane przez gracza. Wszystko jest podpiete pod ISTNIEJACE systemy:
 * {@link Vitals} (tlen, woda, jedzenie, temperatura, choroba), {@link GearEffects} -> Player/SlipSystem
 * (raki, czekan, uprzaz), Props (liny jako punkty asekuracji, ten sam mechanizm co liny stale) i World (namioty).
 */
public final class Expedition {

    public static final int PACK_SLOTS = 18, QUICK_SLOTS = 5;
    public static final float POCKET_KG = 8f;               // udzwig bez plecaka
    private static final float CHANNEL_S = 3.2f;            // czas rozstawiania namiotu / topienia sniegu
    private static final float LODGE_COOLDOWN_S = 420f;

    public static final class Tent {
        public float x, z, rot;
        public final Inventory depot = new Inventory(PACK_SLOTS);
        EverestRegion.Structure structure;
    }

    public static final class Line {
        public final List<float[]> pts = new ArrayList<>();         // {x, z}
        Props.FixedRope rope;
    }

    private final long seed;
    public final Inventory pack = new Inventory(PACK_SLOTS);
    public final Stack[] worn = new Stack[ItemType.Slot.values().length];
    public final ItemType[] quick = new ItemType[QUICK_SLOTS];
    public boolean o2On;
    public int o2Flow = 2;                                  // l/min: 2 albo 4
    public final Map<String, Inventory> depots = new LinkedHashMap<>();
    public final List<Tent> tents = new ArrayList<>();
    public final List<Line> lines = new ArrayList<>();
    private final GearEffects gear = new GearEffects();
    private final List<String> messages = new ArrayList<>();

    private enum Channel { NONE, MELT, PITCH, PACK }
    private Channel channel = Channel.NONE;
    private float channelT;
    private Tent channelTent;
    private float lodgeCooldown;
    private String lastVillage = "";

    public Expedition(long seed) {
        this.seed = seed;
        startKit();
    }

    // ------------------------------------------------------------ zestaw startowy

    public void startKit() {
        java.util.Arrays.fill(worn, null);
        java.util.Arrays.fill(quick, null);
        depots.clear();
        tents.clear();
        lines.clear();
        pack.clear();
        for (ItemType t : new ItemType[]{ItemType.HELMET, ItemType.GOGGLES, ItemType.LIGHT_JACKET, ItemType.GLOVES,
                ItemType.PACK_LARGE, ItemType.HARNESS, ItemType.BOOTS, ItemType.CRAMPONS, ItemType.ICE_AXE}) {
            worn[t.slot.ordinal()] = Stack.of(t, 1);
        }
        refreshCapacity();
        pack.add(ItemType.WATER_BOTTLE, 1, 5f);
        pack.add(ItemType.WATER_BOTTLE, 1, 5f);
        pack.add(ItemType.ENERGY_BAR, 4, 0f);
        pack.add(ItemType.CHOCOLATE, 2, 0f);
        pack.add(ItemType.FUEL, 1, 100f);
        pack.add(ItemType.STOVE, 1, 0f);
        pack.add(ItemType.TENT, 1, 0f);
        pack.add(ItemType.ROPE, 1, 60f);
        pack.add(ItemType.ICE_SCREW, 6, 0f);
        pack.add(ItemType.DIAMOX, 2, 0f);
        pack.add(ItemType.FIRST_AID, 1, 0f);
        quick[0] = ItemType.WATER_BOTTLE;
        quick[1] = ItemType.ENERGY_BAR;
        quick[2] = ItemType.CHOCOLATE;
        quick[3] = ItemType.DIAMOX;
        quick[4] = ItemType.FIRST_AID;
        o2On = false;
    }

    // ------------------------------------------------------------ wyposazenie

    public Stack wornIn(ItemType.Slot s) { return worn[s.ordinal()]; }

    public float capacityKg() {
        Stack b = wornIn(ItemType.Slot.BACKPACK);
        return b != null && !b.broken() ? b.type.packCapacity() : POCKET_KG;
    }

    private void refreshCapacity() { pack.setCapacityKg(capacityKg()); }

    public float wornKg() {
        float w = 0f;
        for (Stack s : worn) if (s != null) w += s.weight();
        return w;
    }

    /** Zaklada przedmiot z plecaka (zamiana z tym, co jest w slocie). */
    public boolean equip(int packIndex) {
        Stack st = pack.get(packIndex);
        if (st == null || st.type.slot == null) return false;
        int si = st.type.slot.ordinal();
        Stack old = worn[si];
        worn[si] = st;
        pack.set(packIndex, old);                            // zamiana w tym samym slocie plecaka
        refreshCapacity();
        say(Lang.f("exp.equip", st.type.nameText()));
        return true;
    }

    /** Zdejmuje przedmiot do plecaka (jesli sie zmiesci). */
    public boolean unequip(ItemType.Slot slot) {
        Stack st = worn[slot.ordinal()];
        if (st == null) return false;
        if (!pack.hasFreeSlot()) { say(Lang.t("exp.full")); return false; }
        worn[slot.ordinal()] = null;
        // plecak nie podlega limitowi masy przy zdejmowaniu (inaczej nie dalo by sie go odlozyc)
        for (int i = 0; i < pack.size(); i++) {
            if (pack.get(i) == null) { pack.set(i, st); break; }
        }
        refreshCapacity();
        say(Lang.f("exp.unequip", st.type.nameText()));
        return true;
    }

    /**
     * Zaklada przedmiot z dowolnego ekwipunku (plecak albo depozyt; przeciaganie na slot wyposazenia, 0.3.4).
     * Poprzednio noszony przedmiot trafia w to samo miejsce zrodla (zamiana). False, gdy przedmiot nie pasuje do slotu.
     */
    public boolean equipFrom(Inventory src, int index, ItemType.Slot target) {
        Stack st = src == null ? null : src.get(index);
        if (st == null || st.type.slot == null) return false;
        if (target != null && st.type.slot != target) { say(Lang.f("exp.wrongslot", st.type.nameText())); return false; }
        if (st.count > 1) {                                    // zakladamy jedna sztuke ze stosu
            if (worn[st.type.slot.ordinal()] != null) { say(Lang.f("exp.wrongslot", st.type.nameText())); return false; }
            worn[st.type.slot.ordinal()] = src.takeOne(index);
        } else {
            Stack old = worn[st.type.slot.ordinal()];
            worn[st.type.slot.ordinal()] = st;
            src.set(index, old);
        }
        refreshCapacity();
        say(Lang.f("exp.equip", st.type.nameText()));
        return true;
    }

    /**
     * Zdejmuje przedmiot na KONKRETNY slot ekwipunku {@code dst} (plecak albo depozyt). Gdy slot jest zajety
     * przedmiotem pasujacym do tego samego miejsca wyposazenia - zamiana (zaklada go). Do plecaka bez limitu masy
     * (jak {@link #unequip}), inaczej nie daloby sie zdjac plecaka.
     */
    public boolean unequipInto(ItemType.Slot slot, Inventory dst, int index) {
        Stack st = worn[slot.ordinal()];
        if (st == null || dst == null || index < 0 || index >= dst.size()) return false;
        Stack there = dst.get(index);
        if (there == null) {
            worn[slot.ordinal()] = null;
            dst.set(index, st);
        } else if (there.type.slot == slot && there.count == 1) {
            worn[slot.ordinal()] = there;
            dst.set(index, st);
            say(Lang.f("exp.equip", there.type.nameText()));
        } else {
            say(Lang.t("exp.slot.busy"));
            return false;
        }
        refreshCapacity();
        say(Lang.f("exp.unequip", st.type.nameText()));
        return true;
    }

    // ------------------------------------------------------------ obliczanie efektow

    public GearEffects gear() { return gear; }

    /** Jakosc sprzetu 0..1: zniszczony = 0, nowy = 1, zuzyty tracy do 40%. */
    private static float q(Stack s) {
        return s == null || s.broken() ? 0f : 0.6f + 0.4f * s.durability01();
    }

    /** Efekty zalozonego sprzetu wynikaja z wlasciwosci (properties) przedmiotow w JSON, nie z kodu. */
    private void recomputeGear() {
        float ins = 0f, impact = 1f, cramp = 0f, braking = 1f, axeQ = 0f;
        boolean harness = false, axe = false;
        for (Stack st : worn) {
            if (st == null || st.broken()) continue;
            ItemType t = st.type;
            ins += t.propF("insulation", 0f) * q(st);
            impact *= t.propF("impactMultiplier", 1f);
            if (t.flag("harness")) harness = true;
            if (t.flag("iceAxe") && (!axe || st.durability01() > axeQ)) {
                axe = true;
                axeQ = st.durability01();
                braking = t.propF("brakingMultiplier", 1f);
            }
            float grip = t.propF("cramponsGrip", 0f);
            if (grip > 0f) cramp = Math.max(cramp, grip * (0.4f + 0.6f * st.durability01()));
        }
        gear.insulation = ins;
        gear.harness = harness;
        gear.axe = axe;
        gear.axeQ = axeQ;
        gear.brakingMul = braking;
        gear.cramponsQ = Math.min(1.5f, cramp);
        gear.impactMul = impact;
        gear.loadKg = pack.weightKg() + 0.5f * wornKg();
        gear.loadRatio = gear.loadKg / 35f;
    }

    // ------------------------------------------------------------ komunikaty

    private void say(String text) { messages.add(text); }

    /** Komunikat dla gracza (toast) z ekranow UI. */
    public void notify(String text) { if (text != null && !text.isEmpty()) say(text); }

    public String consumeMessage() { return messages.isEmpty() ? null : messages.remove(0); }

    // ------------------------------------------------------------ symulacja

    /** Wywolywane co klatke (gdy gra nie jest zatrzymana). */
    public void update(float dt, Session s, Weather w) {
        Player p = s.player;
        Vitals v = s.vitals;
        refreshCapacity();
        recomputeGear();
        v.setColdMul(gear.coldMul());
        v.setLoadMul(gear.loadEffort());
        p.gear = gear;
        if (lodgeCooldown > 0f) lodgeCooldown -= dt;

        // --- tlen z butli
        float supp = 0f;
        if (o2On) {
            Stack bottle = pack.findLeastCharged(ChargeType.OXYGEN);
            if (bottle == null || !pack.hasFlag("oxygenMask")) {
                o2On = false;
                say(Lang.t(bottle == null ? "exp.o2.empty" : "exp.o2.nomask"));
            } else {
                bottle.charge = Math.max(0f, bottle.charge - o2Flow * 0.05f * dt);
                supp = o2Flow / 4f;
            }
        }
        v.setSuppO2(supp);

        // --- zuzycie sprzetu
        SurfaceType surf = p.getSurface();
        boolean moving = p.getSpeed() > 0.6f && p.isOnGround();
        boolean onIce = surf == SurfaceType.ICE || surf == SurfaceType.HARD_SNOW;
        boolean climbing = p.getState() == Player.ClimbState.CLIMBING || p.getState() == Player.ClimbState.STEEP;
        for (int k = 0; k < worn.length; k++) {
            Stack st = worn[k];
            if (st == null || st.type.maxDurability <= 0f) continue;
            ItemType t = st.type;
            float rate = 0f;
            if (moving && onIce) rate += t.propF("wear.ice", 0f);
            if (moving) rate += t.propF("wear.moving", 0f);
            if (climbing) rate += t.propF("wear.climbing", 0f);
            if (p.getSlip().isArresting()) rate += t.propF("wear.arresting", 0f);
            if (v.getBodyTemp() < 35.5f) rate += t.propF("wear.cold", 0f);
            if (rate > 0f) wear(k, rate * dt);
        }

        // --- czynnosci wymagajace stania w miejscu (kuchenka, namiot)
        if (channel != Channel.NONE) updateChannel(dt, s, w);

        // --- wioski: darmowa woda i posilek w gospodzie
        EverestRegion.Waypoint wp = s.world.getGenerator().region().shelterOf(p.getX(), p.getZ());
        if (wp != null && wp.kind == EverestRegion.Kind.VILLAGE) {
            if (!wp.key.equals(lastVillage)) {
                lastVillage = wp.key;
                if (refillWater(5f)) say(Lang.t("exp.refill"));
            }
            if (lodgeCooldown <= 0f && v.getCaloriesPct() < 60f) {
                lodgeCooldown = LODGE_COOLDOWN_S;
                v.eatFood(1500f, 15f);
                say(Lang.t("exp.meal"));
            }
        } else if (wp == null) {
            lastVillage = "";
        }
    }

    private void wear(int slotIndex, float amount) {
        Stack st = worn[slotIndex];
        if (st == null || st.durability <= 0f) return;
        st.durability = Math.max(0f, st.durability - amount);
        if (st.durability <= 0f) say(Lang.f("exp.broken", st.type.nameText()));
    }

    private boolean refillWater(float target) {
        boolean changed = false;
        for (int i = 0; i < pack.size(); i++) {
            Stack b = pack.get(i);
            if (b != null && b.type.chargeType == ChargeType.WATER && b.charge < b.type.maxCharge) { b.charge = b.type.maxCharge; changed = true; }
        }
        return changed;
    }

    // ------------------------------------------------------------ uzycie przedmiotow

    public void useQuick(int i, Session s, Weather w) {
        ItemType t = quick[i];
        if (t == null) return;
        Stack st = bestStackFor(t);
        if (st == null) { say(Lang.f("exp.none", t.nameText())); return; }
        use(st, s, w);
    }

    /** Ktory stos uzyc dla skrotu: napoczety pierwszy; dla butli tlenu tez. */
    private Stack bestStackFor(ItemType t) {
        if (t.maxCharge > 0f && !t.wearable()) {
            Stack s = pack.findLeastCharged(t);
            return s != null ? s : pack.find(t, -1f);
        }
        return pack.find(t, -1f);
    }

    private Stack findByUse(ItemType.Use u) {
        for (int i = 0; i < pack.size(); i++) {
            Stack st = pack.get(i);
            if (st != null && st.type.use == u) return st;
        }
        return null;
    }

    public void drinkShortcut(Session s, Weather w) {
        Stack b = pack.findLeastCharged(ChargeType.WATER);
        if (b == null) { say(Lang.t("exp.nowater")); return; }
        use(b, s, w);
    }

    public void eatShortcut(Session s, Weather w) {
        Stack f = findByUse(ItemType.Use.EAT);
        if (f == null) f = findByUse(ItemType.Use.COOK);
        if (f == null) { say(Lang.t("exp.nofood")); return; }
        use(f, s, w);
    }

    /** Uzycie stosu z plecaka (przycisk UZYJ / skrot). */
    public void use(Stack st, Session s, Weather w) {
        Vitals v = s.vitals;
        switch (st.type.use) {
            case DRINK:
                if (st.charge < 1f) { say(Lang.t("exp.nowater")); break; }
                if (!v.needsDrink()) { say(Lang.t("exp.notthirsty")); break; }
                st.charge -= 1f;
                v.drinkSip();
                say(Lang.t("exp.drink"));
                break;
            case EAT: {
                if (!v.needsFood()) { say(Lang.t("exp.nothungry")); break; }
                v.eatFood(st.type.propF("calories", 300f), st.type.propF("staminaBoost", 10f));
                consumeOne(st);
                say(Lang.t("exp.eat"));
                break;
            }
            case COOK: {
                boolean needStove = st.type.flag("requiresStove");
                float fuel = st.type.propF("fuelCost", 6f);
                if (needStove && !pack.hasFlag("stove")) { say(Lang.t("exp.nostove")); break; }
                if (pack.totalCharge(ChargeType.FUEL) < fuel) { say(Lang.t("exp.nofuel")); break; }
                if (!v.needsFood()) { say(Lang.t("exp.nothungry")); break; }
                boolean exposed = !s.isSheltered() && w.getWindSpeedMs() > 18f;
                pack.drain(ChargeType.FUEL, exposed ? 2f * fuel : fuel);
                v.eatFood(st.type.propF("calories", 900f), st.type.propF("staminaBoost", 12f));
                v.warmBy(st.type.propF("warmth", 0.25f));
                consumeOne(st);
                say(Lang.t("exp.cook"));
                break;
            }
            case MELT:
                startChannel(Channel.MELT, s);
                break;
            case PITCH:
                startChannel(Channel.PITCH, s);
                break;
            case OXYGEN:
                toggleOxygen();
                break;
            case HEAL:
                v.firstAid();
                consumeOne(st);
                say(Lang.t("exp.heal"));
                break;
            case DEX:
                v.takeDexamethasone();
                consumeOne(st);
                say(Lang.t("exp.dex"));
                break;
            case DIAMOX:
                v.takeDiamox();
                consumeOne(st);
                say(Lang.t("exp.diamox"));
                break;
            default:
                if (st.type.slot != null) {
                    for (int i = 0; i < pack.size(); i++) if (pack.get(i) == st) { equip(i); break; }
                }
        }
    }

    private void consumeOne(Stack st) {
        for (int i = 0; i < pack.size(); i++) {
            if (pack.get(i) == st) { pack.takeOne(i); return; }
        }
    }

    public void toggleOxygen() {
        if (o2On) { o2On = false; say(Lang.t("exp.o2.off")); return; }
        if (!pack.hasFlag("oxygenMask")) { say(Lang.t("exp.o2.nomask")); return; }
        if (pack.findWithCharge(ChargeType.OXYGEN) == null) { say(Lang.t("exp.o2.nobottle")); return; }
        o2On = true;
        say(Lang.f("exp.o2.on", o2Flow));
    }

    public void cycleOxygenFlow() {
        o2Flow = o2Flow == 2 ? 4 : 2;
        say(Lang.f("exp.o2.flow", o2Flow));
    }

    // ------------------------------------------------------------ czynnosci "kanalowe"

    private void startChannel(Channel c, Session s) {
        if (channel != Channel.NONE) return;
        Player p = s.player;
        if (c == Channel.MELT) {
            if (!pack.hasFlag("stove")) { say(Lang.t("exp.nostove")); return; }
            if (pack.totalCharge(ChargeType.FUEL) < 3f) { say(Lang.t("exp.melt.nofuel")); return; }
            boolean any = false;
            for (int i = 0; i < pack.size(); i++) {
                Stack b = pack.get(i);
                if (b != null && b.type.chargeType == ChargeType.WATER && b.charge < b.type.maxCharge) any = true;
            }
            if (!any) { say(Lang.t("exp.melt.nobottle")); return; }
            say(Lang.t("exp.melt.start"));
        } else {
            if (pack.count(ItemType.TENT) == 0) { say(Lang.t("exp.pitch.notent")); return; }
            if (p.getSlopeTan() > 0.45f || !p.isOnGround()) { say(Lang.t("exp.pitch.bad")); return; }
            if (nearestTent(p.getX(), p.getZ(), 6f) != null || s.world.getGenerator().region().shelterOf(p.getX(), p.getZ()) != null) {
                say(Lang.t("exp.pitch.near"));
                return;
            }
            say(Lang.t("exp.pitch.start"));
        }
        channel = c;
        channelT = 0f;
        channelTent = null;
    }

    /** T: rozstaw namiot (jesli brak namiotu obok) albo zwin najblizszy. */
    public void pitchOrPack(Session s) {
        if (channel != Channel.NONE) return;
        Player p = s.player;
        Tent near = nearestTent(p.getX(), p.getZ(), 3.5f);
        if (near != null) {
            if (near.depot.all().size() > 0) { say(Lang.t("exp.pack.full")); return; }
            channel = Channel.PACK;
            channelT = 0f;
            channelTent = near;
            say(Lang.t("exp.pack.start"));
        } else {
            startChannel(Channel.PITCH, s);
        }
    }

    public boolean channelActive() { return channel != Channel.NONE; }
    public float channelProgress() { return Math.min(1f, channelT / CHANNEL_S); }
    public String channelLabelKey() {
        switch (channel) {
            case MELT: return "exp.channel.melt";
            case PITCH: return "exp.channel.pitch";
            case PACK: return "exp.channel.pack";
            default: return "";
        }
    }

    private void updateChannel(float dt, Session s, Weather w) {
        Player p = s.player;
        if (p.getSpeed() > 0.8f || !p.isOnGround() || p.getSlip().isSliding()) {
            say(Lang.t(channel == Channel.MELT ? "exp.melt.cancel" : "exp.channel.cancel"));
            channel = Channel.NONE;
            return;
        }
        channelT += dt;
        if (channelT < CHANNEL_S) return;
        Channel c = channel;
        channel = Channel.NONE;
        if (c == Channel.MELT) {
            boolean exposed = !s.isSheltered() && w.getWindSpeedMs() > 15f;
            float costPerSip = exposed ? 5f : 2.5f;
            int filled = 0;
            for (int i = 0; i < pack.size(); i++) {
                Stack b = pack.get(i);
                if (b == null || b.type.chargeType != ChargeType.WATER) continue;
                while (b.charge < b.type.maxCharge - 0.01f && pack.totalCharge(ChargeType.FUEL) >= costPerSip) {
                    pack.drain(ChargeType.FUEL, costPerSip);
                    b.charge = Math.min(b.type.maxCharge, b.charge + 1f);
                    filled++;
                }
            }
            say(filled > 0 ? Lang.f("exp.melt.done", filled) : Lang.t("exp.melt.nofuel"));
        } else if (c == Channel.PITCH) {
            Stack tent = pack.find(ItemType.TENT, -1f);
            if (tent == null) return;
            consumeOne(tent);
            Tent t = new Tent();
            t.x = p.getX();
            t.z = p.getZ();
            t.rot = 6.28f * Math.abs((float) Math.sin(t.x * 0.37f + t.z * 0.11f));
            addTentToWorld(s.world, t);
            tents.add(t);
            s.lastCampX = t.x;
            s.lastCampZ = t.z;
            say(Lang.t("exp.pitch.done"));
        } else if (c == Channel.PACK && channelTent != null) {
            if (pack.add(ItemType.TENT, 1, 0f) != 0) { say(Lang.t("exp.full")); return; }
            removeTentFromWorld(s.world, channelTent);
            tents.remove(channelTent);
            say(Lang.t("exp.pack.done"));
        }
    }

    // ------------------------------------------------------------ namioty

    public Tent nearestTent(float x, float z, float r) {
        Tent best = null;
        float bd = r * r;
        for (Tent t : tents) {
            float d = (t.x - x) * (t.x - x) + (t.z - z) * (t.z - z);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    private void addTentToWorld(World world, Tent t) {
        t.structure = new EverestRegion.Structure(EverestRegion.Structure.TENT, t.x, t.z, t.rot, 1.25f, 1.5f,
                Math.abs(Float.floatToIntBits(t.x * 3.1f + t.z)) % 6, Float.floatToIntBits(t.x) ^ Float.floatToIntBits(t.z));
        world.addDynamicStructure(t.structure);
    }

    private void removeTentFromWorld(World world, Tent t) {
        if (t.structure != null) world.removeDynamicStructure(t.structure);
    }

    // ------------------------------------------------------------ depozyty

    /** Depozyt dostepny w tym miejscu: wlasny namiot albo oboz/wioska. Etykieta w out[0] (klucz Lang). */
    public Inventory activeDepot(Session s, String[] labelOut) {
        Player p = s.player;
        Tent t = nearestTent(p.getX(), p.getZ(), 3.5f);
        if (t != null) {
            if (labelOut != null) labelOut[0] = Lang.t("depot.tent");
            return t.depot;
        }
        EverestRegion.Waypoint w = s.world.getGenerator().region().shelterOf(p.getX(), p.getZ());
        if (w == null) return null;
        if (labelOut != null) labelOut[0] = Lang.f("depot.camp", Lang.opt("place." + w.key, w.key));
        return depotAt(w.key);
    }

    public Inventory depotAt(String key) {
        Inventory d = depots.get(key);
        if (d == null) {
            d = new Inventory(PACK_SLOTS);
            seedDepot(key, d);
            depots.put(key, d);
        }
        return d;
    }

    /** Poczatkowa zawartosc depozytu: deterministyczna (ziarno + miejsce), rosnaca z wysokoscia obozu. */
    private void seedDepot(String key, Inventory d) {
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + key.hashCode() * 31L + 0x5151);
        switch (key) {
            case "lukla":
                d.add(ItemType.ENERGY_BAR, 3 + r.nextInt(3), 0f);
                break;
            case "phakding":
                d.add(ItemType.CHOCOLATE, 2, 0f);
                d.add(ItemType.WATER_BOTTLE, 1, 5f);
                break;
            case "namche":                                          // ostatni "sklep": ubrania i leki
                d.add(ItemType.DOWN_JACKET, 1, 100f);
                d.add(ItemType.PACK_SMALL, 1, 100f);
                d.add(ItemType.FUEL, 1, 100f);
                d.add(ItemType.TENT, 1, 0f);
                d.add(ItemType.DIAMOX, 4, 0f);
                d.add(ItemType.DEXAMETHASONE, 2, 0f);
                d.add(ItemType.ENERGY_BAR, 6, 0f);
                d.add(ItemType.DRIED_MEAL, 3, 0f);
                break;
            case "tengboche":
                d.add(ItemType.ENERGY_BAR, 4, 0f);
                d.add(ItemType.CHOCOLATE, 2, 0f);
                d.add(ItemType.FIRST_AID, 1, 0f);
                break;
            case "dingboche":
                d.add(ItemType.FUEL, 1, 100f);
                d.add(ItemType.DRIED_MEAL, 3, 0f);
                d.add(ItemType.DIAMOX, 3, 0f);
                break;
            case "lobuche":
                d.add(ItemType.FUEL, 1, 100f);
                d.add(ItemType.DEXAMETHASONE, 1, 0f);
                d.add(ItemType.ENERGY_BAR, 4, 0f);
                d.add(ItemType.O2_MASK, 1, 0f);
                break;
            case "gorakshep":
                d.add(ItemType.FUEL, 1, 100f);
                d.add(ItemType.DRIED_MEAL, 4, 0f);
                d.add(ItemType.OXYGEN_BOTTLE, 1, 100f);
                break;
            case "ebc":                                             // glowny magazyn wyprawy
                d.add(ItemType.OXYGEN_BOTTLE, 3, 100f);
                d.add(ItemType.FUEL, 2, 100f);
                d.add(ItemType.DRIED_MEAL, 6, 0f);
                d.add(ItemType.ICE_SCREW, 8, 0f);
                d.add(ItemType.ROPE, 1, 60f);
                d.add(ItemType.DEXAMETHASONE, 2, 0f);
                d.add(ItemType.ENERGY_BAR, 5, 0f);
                d.add(ItemType.O2_MASK, 1, 0f);
                break;
            case "camp1":
                d.add(ItemType.OXYGEN_BOTTLE, 1, 100f);
                d.add(ItemType.FUEL, 1, 100f);
                d.add(ItemType.ENERGY_BAR, 3, 0f);
                d.add(ItemType.DRIED_MEAL, 2, 0f);
                break;
            case "camp2":
                d.add(ItemType.OXYGEN_BOTTLE, 2, 100f);
                d.add(ItemType.FUEL, 2, 100f);
                d.add(ItemType.DRIED_MEAL, 4, 0f);
                d.add(ItemType.ICE_SCREW, 6, 0f);
                d.add(ItemType.ROPE, 1, 60f);
                break;
            case "camp3":
                d.add(ItemType.OXYGEN_BOTTLE, 2, 100f);
                d.add(ItemType.FUEL, 1, 100f);
                d.add(ItemType.DRIED_MEAL, 3, 0f);
                d.add(ItemType.DEXAMETHASONE, 2, 0f);
                break;
            default:
                break;
        }
    }

    /** Przeniesienie stosu z plecaka do depozytu. */
    public boolean store(int packIndex, Inventory depot) {
        Stack st = pack.get(packIndex);
        if (st == null || depot == null) return false;
        if (!depot.add(st)) { say(Lang.t("exp.depot.full")); return false; }
        pack.set(packIndex, null);
        return true;
    }

    /** Przeniesienie stosu z depozytu do plecaka (z limitem udzwigu). */
    public boolean take(Inventory depot, int index) {
        Stack st = depot == null ? null : depot.get(index);
        if (st == null) return false;
        if (!pack.add(st)) { say(Lang.t("exp.full")); return false; }
        depot.set(index, null);
        return true;
    }

    /** Upuszczenie: w obozie/namiocie trafia do depozytu, w terenie zostaje na ziemi (DroppedItems, zapisywane). */
    public void drop(int packIndex, Session s) {
        Stack st = pack.get(packIndex);
        if (st == null) return;
        if (!st.type.canDo("drop")) { say(Lang.f("exp.nodrop", st.type.nameText())); return; }
        Inventory d = activeDepot(s, null);
        if (d != null && d.canFit(st)) {
            pack.set(packIndex, null);
            if (d.add(st)) { say(Lang.t("exp.depot.stored")); return; }
            pack.set(packIndex, st);                 // zabezpieczenie: nic nie ginie
            return;
        }
        Player p = s.player;
        double ang = st.uid * 2.4;                          // rozsuniecie, zeby kolejne przedmioty nie lezaly w jednym punkcie
        float fx = p.getX() + (float) Math.cos(ang) * 1.1f, fz = p.getZ() + (float) Math.sin(ang) * 1.1f;
        pack.set(packIndex, null);
        if (s.dropped.drop(st, fx, fz)) {
            say(Lang.f("exp.dropped", st.type.nameText()));
        } else {
            pack.set(packIndex, st);                 // limit przedmiotow w swiecie - przedmiot zostaje w plecaku
            say(Lang.t("exp.drop.limit"));
        }
    }

    /** Tryb deweloperski (F8 przy wlaczonym debugu): dodaje po 1 sztuce kazdego przedmiotu z modow / z katalogu uzytkownika. */
    public int giveModItems() {
        int n = 0;
        for (ItemType t : ItemRegistry.all()) {
            if (t.source.equals("summit")) continue;
            if (pack.add(t, 1, t.chargeType != ChargeType.NONE ? t.maxCharge : t.maxDurability) == 0) n++;
        }
        return n;
    }

    /** E: podnosi najblizszy upuszczony przedmiot (zasieg {@link DroppedItems#PICKUP_RADIUS}). */
    public boolean pickupNearby(Session s) {
        DroppedItems.Item it = s.dropped.nearest(s.player.getX(), s.player.getZ(), DroppedItems.PICKUP_RADIUS);
        if (it == null) return false;
        if (s.dropped.pickup(it, pack)) {
            say(Lang.f("exp.pickup", it.stack.type.nameText()));
            return true;
        }
        say(Lang.t("exp.full"));
        return false;
    }

    // ------------------------------------------------------------ liny i sruby lodowe

    private Line lineEndNear(float x, float z, float r) {
        Line best = null;
        float bd = r * r;
        for (Line l : lines) {
            float[] e = l.pts.get(l.pts.size() - 1);
            float d = (e[0] - x) * (e[0] - x) + (e[1] - z) * (e[1] - z);
            if (d < bd) { bd = d; best = l; }
        }
        return best;
    }

    /** G: wkreca srube lodowa i przedluza line asekuracyjna (zuzywa linę wg odleglosci). */
    public void placeAnchor(Session s) {
        Player p = s.player;
        if (!pack.hasFlag("iceScrew")) { say(Lang.t("exp.anchor.noscrew")); return; }
        if (pack.totalCharge(ChargeType.ROPE) <= 0f) { say(Lang.t("exp.anchor.norope")); return; }
        if (p.getSlopeTan() > 3f || !p.isOnGround()) return;
        Line cur = lineEndNear(p.getX(), p.getZ(), 32f);
        if (cur == null) {
            Line l = new Line();
            l.pts.add(new float[]{p.getX(), p.getZ()});
            lines.add(l);
            pack.removeOneFlag("iceScrew");
            rebuildLine(l, s.world);
            say(Lang.t("exp.anchor.first"));
            return;
        }
        float[] e = cur.pts.get(cur.pts.size() - 1);
        float d = (float) Math.hypot(p.getX() - e[0], p.getZ() - e[1]);
        if (d < 4f) { say(Lang.t("exp.anchor.close")); return; }
        float need = d * 1.1f;
        if (pack.totalCharge(ChargeType.ROPE) < need) { say(Lang.t("exp.anchor.norope")); return; }
        pack.drain(ChargeType.ROPE, need);
        pack.removeOneFlag("iceScrew");
        cur.pts.add(new float[]{p.getX(), p.getZ()});
        rebuildLine(cur, s.world);
        say(Lang.f("exp.anchor.added", Math.round(need)));
    }

    /** H: wykreca ostatnia srube najblizszej liny i odzyskuje line. */
    public void removeAnchor(Session s) {
        Player p = s.player;
        Line cur = lineEndNear(p.getX(), p.getZ(), 4f);
        if (cur == null) { say(Lang.t("exp.anchor.none")); return; }
        int n = cur.pts.size();
        float[] last = cur.pts.get(n - 1);
        if (n >= 2) {
            float[] prev = cur.pts.get(n - 2);
            float back = (float) Math.hypot(last[0] - prev[0], last[1] - prev[1]) * 0.9f;
            Stack rope = pack.findWithCharge(ChargeType.ROPE);
            if (rope != null) rope.charge = Math.min(rope.type.maxCharge, rope.charge + back);
            else pack.add(ItemType.ROPE, 1, Math.min(60f, back));
        }
        pack.add(ItemType.ICE_SCREW, 1, 0f);
        cur.pts.remove(n - 1);
        if (cur.pts.isEmpty()) {
            removeLine(cur, s.world);
            lines.remove(cur);
        } else {
            rebuildLine(cur, s.world);
        }
        say(Lang.t("exp.anchor.removed"));
    }

    private void removeLine(Line l, World world) {
        if (l.rope != null) {
            world.getProps().removeDynamicRope(l.rope);
            for (float[] p : l.pts) world.markDirtyAround(p[0], p[1], 20f);
            world.markDirtyAround(l.rope.x[0], l.rope.z[0], 20f);
        }
        l.rope = null;
    }

    private void rebuildLine(Line l, World world) {
        if (l.rope != null) {
            world.getProps().removeDynamicRope(l.rope);
            for (int i = 0; i < l.rope.anchors(); i++) world.markDirtyAround(l.rope.x[i], l.rope.z[i], 20f);
        }
        int n = l.pts.size();
        float[] x = new float[n], y = new float[n], z = new float[n];
        for (int i = 0; i < n; i++) {
            x[i] = l.pts.get(i)[0];
            z[i] = l.pts.get(i)[1];
            y[i] = world.groundHeight(x[i], z[i]);
        }
        l.rope = new Props.FixedRope(x, y, z, world.getGenerator().hash((int) x[0], (int) z[0], 977));
        world.getProps().addDynamicRope(l.rope);
        for (int i = 0; i < n; i++) world.markDirtyAround(x[i], z[i], 20f);
    }

    // ------------------------------------------------------------ zapis

    // ---- JSON (0.3.2): trzy niezalezne dokumenty zapisu - inventory.json, equipment.json, camps.json

    public Map<String, Object> inventoryJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", 1);
        m.put("packSlots", pack.size());
        m.put("capacityKg", capacityKg());
        m.put("nextInstanceId", Stack.nextUid());
        m.put("slots", pack.toJson());
        List<Object> hb = new ArrayList<>();
        for (ItemType t : quick) hb.add(t == null ? null : t.id.toString());
        m.put("hotbar", hb);
        return m;
    }

    public Map<String, Object> equipmentJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", 1);
        List<Object> l = new ArrayList<>();
        for (ItemType.Slot sl : ItemType.Slot.values()) {
            Stack st = worn[sl.ordinal()];
            if (st == null) continue;
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("slot", sl.name().toLowerCase());
            e.put("uid", st.uid);
            e.put("item", st.type.id.toString());
            e.put("durability", st.durability);
            if (st.type.maxCharge > 0f) e.put("charge", st.charge);
            l.add(e);
        }
        m.put("worn", l);
        m.put("oxygenOn", o2On);
        m.put("oxygenFlow", o2Flow);
        return m;
    }

    public Map<String, Object> campsJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", 1);
        List<Object> ds = new ArrayList<>();
        for (Map.Entry<String, Inventory> e : depots.entrySet()) {
            ds.add(Json.obj("key", e.getKey(), "slots", e.getValue().toJson()));
        }
        m.put("depots", ds);
        List<Object> ts = new ArrayList<>();
        for (Tent t : tents) ts.add(Json.obj("x", t.x, "z", t.z, "rot", t.rot, "slots", t.depot.toJson()));
        m.put("tents", ts);
        List<Object> ls = new ArrayList<>();
        for (Line l : lines) {
            List<Object> pts = new ArrayList<>();
            for (float[] a : l.pts) pts.add(java.util.Arrays.asList((Object) (double) a[0], (double) a[1]));
            ls.add(Json.obj("points", pts));
        }
        m.put("lines", ls);
        return m;
    }

    /** Wczytuje inventory.json + equipment.json; zwraca ostrzezenia (naprawione dane). */
    public List<String> loadItems(Json.Obj inv, Json.Obj eq) {
        List<String> warn = new ArrayList<>();
        java.util.Arrays.fill(worn, null);
        for (Object o : eq.list("worn")) {
            Json.Obj e = new Json.Obj(o);
            ItemType t = ItemRegistry.byName(e.str("item", ""));
            if (t == null) t = ItemRegistry.getOrMissing(e.str("item", ""));
            if (t == null) { warn.add("equipment: niepoprawny przedmiot " + e.str("item", "?")); continue; }
            ItemType.Slot slot = t.slot;
            if (slot == null) {
                // przedmiot nieznany (brak moda) - slot z zapisu, by dane nie zginely
                try { slot = ItemType.Slot.valueOf(e.str("slot", "").toUpperCase()); } catch (IllegalArgumentException ex) { warn.add("equipment: zly slot"); continue; }
            }
            if (worn[slot.ordinal()] != null) { warn.add("equipment: zdublowany slot " + slot); continue; }
            Stack st = new Stack(t, 1, e.flt("charge", t.maxCharge), e.flt("durability", t.maxDurability));
            long uid = e.lng("uid", 0);
            if (uid > 0) st.uid = uid;
            Stack.reserveUids(st.uid);
            worn[slot.ordinal()] = st;
        }
        o2On = eq.bool("oxygenOn", false);
        o2Flow = eq.integer("oxygenFlow", 2) == 4 ? 4 : 2;
        refreshCapacity();
        warn.addAll(pack.fromJson(inv.list("slots")));
        Stack.reserveUids(inv.lng("nextInstanceId", 1) - 1);
        java.util.Arrays.fill(quick, null);
        List<Object> hb = inv.list("hotbar");
        for (int i = 0; i < quick.length && i < hb.size(); i++) {
            Object o = hb.get(i);
            quick[i] = o instanceof String ? ItemRegistry.getOrMissing((String) o) : null;
        }
        // jedna instancja (uid) tylko w jednym miejscu: sprzet ma pierwszenstwo
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (Stack w : worn) if (w != null) seen.add(w.uid);
        for (int i = 0; i < pack.size(); i++) {
            Stack st = pack.get(i);
            if (st != null && !seen.add(st.uid)) { st.uid = Stack.nextUid(); Stack.reserveUids(st.uid); warn.add("ekwipunek: zduplikowany uid"); }
        }
        return warn;
    }

    /** Wczytuje camps.json (depozyty, namioty, liny). Wywolywane po utworzeniu swiata. */
    public void loadCamps(Json.Obj c, World world) {
        depots.clear();
        for (Object o : c.list("depots")) {
            Json.Obj e = new Json.Obj(o);
            String k = e.str("key", null);
            if (k == null) continue;
            Inventory d = new Inventory(PACK_SLOTS);
            d.fromJson(e.list("slots"));
            depots.put(k, d);
        }
        for (Tent t : new ArrayList<>(tents)) removeTentFromWorld(world, t);
        tents.clear();
        for (Object o : c.list("tents")) {
            Json.Obj e = new Json.Obj(o);
            Tent t = new Tent();
            t.x = e.flt("x", 0f);
            t.z = e.flt("z", 0f);
            t.rot = e.flt("rot", 0f);
            t.depot.fromJson(e.list("slots"));
            addTentToWorld(world, t);
            tents.add(t);
        }
        for (Line l : new ArrayList<>(lines)) removeLine(l, world);
        lines.clear();
        for (Object o : c.list("lines")) {
            Line l = new Line();
            for (Object pt : new Json.Obj(o).list("points")) {
                if (pt instanceof List && ((List<?>) pt).size() >= 2 && ((List<?>) pt).get(0) instanceof Number && ((List<?>) pt).get(1) instanceof Number) {
                    l.pts.add(new float[]{((Number) ((List<?>) pt).get(0)).floatValue(), ((Number) ((List<?>) pt).get(1)).floatValue()});
                }
            }
            if (l.pts.isEmpty()) continue;
            lines.add(l);
            rebuildLine(l, world);
        }
    }

    // ---- zapis 0.3.1 (slot1.properties) - wylacznie do migracji

    /** Wczytuje stan wyprawy z zapisu 0.3.1; brak kluczy (zapis z 0.3.0) = zestaw startowy. */
    public void loadLegacy(Properties p, World world) {
        if (p.getProperty("exp.pack") == null) { startKit(); return; }
        java.util.Arrays.fill(worn, null);
        String w = p.getProperty("exp.worn", "");
        if (!w.isEmpty()) {
            for (String part : w.split(";")) {
                String[] f = part.split(":");
                ItemType t = f.length == 2 ? ItemRegistry.byName(f[0]) : null;
                if (t == null || t.slot == null) continue;
                try { worn[t.slot.ordinal()] = new Stack(t, 1, Float.parseFloat(f[1])); } catch (NumberFormatException ignored) { }
            }
        }
        refreshCapacity();
        pack.decodeLegacy(p.getProperty("exp.pack"));
        String[] qk = p.getProperty("exp.quick", "").split(",");
        for (int i = 0; i < quick.length; i++) quick[i] = i < qk.length ? ItemRegistry.byName(qk[i]) : null;
        o2On = Boolean.parseBoolean(p.getProperty("exp.o2on", "false"));
        o2Flow = "4".equals(p.getProperty("exp.o2flow")) ? 4 : 2;
        depots.clear();
        int dn = intOf(p, "exp.depots");
        for (int i = 0; i < dn; i++) {
            String k = p.getProperty("exp.depot." + i + ".key");
            if (k == null) continue;
            Inventory d = new Inventory(PACK_SLOTS);
            d.decodeLegacy(p.getProperty("exp.depot." + i + ".inv", ""));
            depots.put(k, d);
        }
        for (Tent t : new ArrayList<>(tents)) removeTentFromWorld(world, t);
        tents.clear();
        int tn = intOf(p, "exp.tents");
        for (int i = 0; i < tn; i++) {
            String[] f = p.getProperty("exp.tent." + i + ".pos", "").split(",");
            if (f.length < 3) continue;
            try {
                Tent t = new Tent();
                t.x = Float.parseFloat(f[0]);
                t.z = Float.parseFloat(f[1]);
                t.rot = Float.parseFloat(f[2]);
                t.depot.decodeLegacy(p.getProperty("exp.tent." + i + ".inv", ""));
                addTentToWorld(world, t);
                tents.add(t);
            } catch (NumberFormatException ignored) { }
        }
        for (Line l : new ArrayList<>(lines)) removeLine(l, world);
        lines.clear();
        int ln = intOf(p, "exp.lines");
        for (int i = 0; i < ln; i++) {
            String text = p.getProperty("exp.line." + i, "");
            if (text.isEmpty()) continue;
            Line l = new Line();
            for (String a : text.split(";")) {
                String[] f = a.split(",");
                if (f.length < 2) continue;
                try { l.pts.add(new float[]{Float.parseFloat(f[0]), Float.parseFloat(f[1])}); } catch (NumberFormatException ignored) { }
            }
            if (l.pts.isEmpty()) continue;
            lines.add(l);
            rebuildLine(l, world);
        }
    }

    private static int intOf(Properties p, String k) {
        try { return Integer.parseInt(p.getProperty(k, "0")); } catch (NumberFormatException e) { return 0; }
    }
}
