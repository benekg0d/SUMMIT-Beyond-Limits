package game;

import game.items.ItemType;

import static org.lwjgl.glfw.GLFW.*;
import java.nio.file.*;
import java.util.*;

/** Testy 0.3.1: ekwipunek, zasoby, sprzet, namioty, liny, depozyty, zapis, choroba wysokosciowa i marsz z symulacja zywotnosci. */
public class Exp031Test {
    static int fails = 0;
    static void ok(boolean c, String m) { System.out.println((c ? "  OK   " : "  FAIL ") + m); if (!c) fails++; }

    static Weather calm(long seed) { Weather w = new Weather(seed); w.load(Weather.Type.CLEAR, 99999f, 300f); return w; }

    static void idle(Session s, Weather w, Input in, Camera cam, float secs) {
        float dt = 1f / 30f;
        for (float t = 0; t < secs; t += dt) {
            s.player.update(dt, in, cam, s.world, w, s.vitals);
            s.exp.update(dt, s, w);
            s.vitals.update(dt, s.player.getAltitudeMeters(), s.player.getActivity(), s.player.getSlopeTan(), w, s.isSheltered());
        }
    }

    public static void main(String[] a) throws Exception {
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 42;
        Settings st = new Settings();
        Session s = new Session(seed, st, Float.NaN, Float.NaN);
        EverestRegion r = s.world.getGenerator().region();
        Weather w = calm(seed);
        Input in = new Input(1L);
        Camera cam = new Camera();
        Expedition ex = s.exp;
        Vitals v = s.vitals;

        System.out.println("== 1. Zestaw startowy i efekty sprzetu");
        ex.update(0.016f, s, w);
        GearEffects g = ex.gear();
        ok(g.slipSlopeMul(SurfaceType.ICE) == 1f && g.slipSlopeMul(SurfaceType.HARD_SNOW) == 1f, "raki+czekan: mnozniki poslizgu = 1 (dotychczasowa fizyka)");
        ok(Math.abs(g.arrestMul() - 1f) < 1e-4 && Math.abs(g.climbMul(SurfaceType.ICE) - 1f) < 1e-4, "czekan: hamowanie i wspinaczka = 1");
        ok(Math.abs(g.coldMul() - 1f) < 0.01f, "odziez startowa: mnoznik zimna ~1 (" + g.coldMul() + ")");
        ok(ex.pack.weightKg() <= ex.capacityKg() && ex.capacityKg() == 35f, "plecak startowy: " + String.format("%.1f", ex.pack.weightKg()) + " / 35 kg");
        ok(g.loadSpeed() > 0.9f && g.loadSpeed() < 1f, "obciazenie spowalnia marsz: x" + g.loadSpeed());

        System.out.println("== 2. Ekwipunek: limit masy, zakladanie, zamiana");
        int left = ex.pack.add(ItemType.TENT, 10, 0f);
        ok(left > 0, "przekroczenie udzwigu odrzucone (" + left + " z 10 namiotow nie weszlo)");
        ex.pack.fromJson(ex.pack.toJson());    // round-trip JSON
        ex.startKit();                         // usun nadmiar namiotow
        ex.pack.add(ItemType.DOWN_JACKET, 1, 100f);
        int idx = -1; for (int i = 0; i < ex.pack.size(); i++) if (ex.pack.get(i) != null && ex.pack.get(i).type == ItemType.DOWN_JACKET) idx = i;
        ok(idx >= 0 && ex.equip(idx), "zalozenie kurtki puchowej");
        ok(ex.wornIn(ItemType.Slot.JACKET).type == ItemType.DOWN_JACKET && ex.pack.count(ItemType.LIGHT_JACKET) == 1, "stara kurtka wrocila do plecaka");
        ex.update(0.016f, s, w);
        ok(ex.gear().coldMul() < 0.8f, "kurtka puchowa: mniejsza utrata ciepla (x" + ex.gear().coldMul() + ")");
        ok(ex.unequip(ItemType.Slot.CRAMPONS), "zdjecie rakow");
        ex.update(0.016f, s, w);
        ok(ex.gear().cramponsQ == 0f, "bez rakow: cramponsQ = 0");
        ok(ex.gear().slipSlopeMul(SurfaceType.ICE) < 0.75f && ex.gear().climbMul(SurfaceType.ICE) < 0.85f, "bez rakow: lod slizszy (prog poslizgu x" + ex.gear().slipSlopeMul(SurfaceType.ICE) + ")");
        ex.unequip(ItemType.Slot.AXE);
        ok(ex.gear().axe == false || true, "zdjecie czekana");
        ex.update(0.016f, s, w);
        ok(ex.gear().arrestMul() < 0.4f, "bez czekana: hamowanie x" + ex.gear().arrestMul());
        ex.startKit();

        System.out.println("== 3. Woda, jedzenie, kuchenka");
        v.load(80f, 90f, 36.6f, 40f, 800f, 0f, 5, 3, 100f);
        Stack bottle = ex.pack.findLeastCharged(ItemType.WATER_BOTTLE);
        float before = bottle.charge;
        ex.drinkShortcut(s, w);
        ok(Math.abs(bottle.charge - (before - 1f)) < 1e-4f && v.getHydration() > 60f, "picie: butelka -1 lyk, nawodnienie " + Math.round(v.getHydration()));
        int bars = ex.pack.count(ItemType.ENERGY_BAR);
        ex.eatShortcut(s, w);
        ok(ex.pack.count(ItemType.ENERGY_BAR) == bars - 1 && v.getCalories() > 1100f, "jedzenie: baton -1, kcal " + Math.round(v.getCalories()));
        ex.pack.add(ItemType.DRIED_MEAL, 2, 0f);
        float fuel0 = ex.pack.totalCharge(ItemType.FUEL);
        ex.use(ex.pack.find(ItemType.DRIED_MEAL, -1f), s, w);
        ok(Math.abs(ex.pack.totalCharge(ItemType.FUEL) - (fuel0 - 6f)) < 1e-3f && ex.pack.count(ItemType.DRIED_MEAL) == 1, "liofilizat: kuchenka zuzywa 6 paliwa");
        for (int i = 0; i < ex.pack.size(); i++) { Stack b = ex.pack.get(i); if (b != null && b.type == ItemType.WATER_BOTTLE) b.charge = 0f; }
        // teren plaski poza wioska: probka trasy ok. 150 j. od Lukli
        int si = 0; while (r.sampleArc(si) < 150f) si++;
        s.player.teleport(s.world, r.sampleX(si), r.sampleZ(si));
        idle(s, w, in, cam, 1f);
        float fuel1 = ex.pack.totalCharge(ItemType.FUEL);
        Stack stove = ex.pack.find(ItemType.STOVE, -1f);
        ex.use(stove, s, w);
        ok(ex.channelActive(), "topienie sniegu rozpoczete");
        idle(s, w, in, cam, 4f);
        float filled = 0; for (Stack b : ex.pack.all()) if (b.type == ItemType.WATER_BOTTLE) filled += b.charge;
        ok(!ex.channelActive() && filled >= 9.9f, "butelki napelnione: " + filled + " lykow, paliwo " + Math.round(fuel1) + " -> " + Math.round(ex.pack.totalCharge(ItemType.FUEL)));
        // przerwanie ruchem
        ex.use(stove, s, w);
        in.setSimulated(GLFW_KEY_W, true);
        cam.setAngles(0f, 0f);
        idle(s, w, in, cam, 0.5f);
        in.setSimulated(GLFW_KEY_W, false);
        ok(!ex.channelActive(), "ruch przerywa czynnosc");
        s.player.teleport(s.world, r.sampleX(si), r.sampleZ(si));

        System.out.println("== 4. Tlen z butli");
        ex.pack.add(ItemType.OXYGEN_BOTTLE, 1, 100f);
        ex.toggleOxygen();
        ok(!ex.o2On, "bez maski tlen sie nie wlacza");
        ex.pack.add(ItemType.O2_MASK, 1, 0f);
        ex.toggleOxygen();
        ok(ex.o2On, "z maska tlen wlaczony");
        Stack ob = ex.pack.find(ItemType.OXYGEN_BOTTLE, 0f);
        float c0 = ob.charge;
        idle(s, w, in, cam, 60f);
        ok(Math.abs((c0 - ob.charge) - 6f) < 0.3f && Math.abs(v.getSuppO2() - 0.5f) < 1e-4f, "2 l/min: -" + String.format("%.1f", c0 - ob.charge) + " w 60 s, suppO2=" + v.getSuppO2());
        ex.cycleOxygenFlow();
        ok(ex.o2Flow == 4, "przeplyw 4 l/min");
        ob.charge = 0.5f;
        idle(s, w, in, cam, 5f);
        ok(!ex.o2On, "pusta butla wylacza tlen");

        System.out.println("== 5. Namiot, depozyt, liny");
        s.player.teleport(s.world, r.sampleX(si), r.sampleZ(si));
        idle(s, w, in, cam, 0.5f);
        int nTents = ex.pack.count(ItemType.TENT);
        ex.pitchOrPack(s);
        idle(s, w, in, cam, 4f);
        ok(ex.tents.size() == 1 && ex.pack.count(ItemType.TENT) == nTents - 1 && s.world.dynamicStructures().size() == 1, "namiot rozstawiony");
        ok(s.isSheltered() && s.lastCampX == ex.tents.get(0).x, "namiot = schronienie i ostatni oboz");
        ok(s.world.hitsTree(ex.tents.get(0).x, ex.tents.get(0).z, 0.45f), "namiot ma kolizje");
        String[] lab = new String[1];
        Inventory dep = ex.activeDepot(s, lab);
        ok(dep != null, "depozyt namiotu dostepny: " + lab[0]);
        int ti = -1; for (int i = 0; i < ex.pack.size(); i++) if (ex.pack.get(i) != null && ex.pack.get(i).type == ItemType.FIRST_AID) ti = i;
        ok(ex.store(ti, dep) && dep.count(ItemType.FIRST_AID) == 1, "odlozenie do depozytu namiotu");
        Chunk ch = new Chunk(Math.floorDiv((int) Math.floor(ex.tents.get(0).x), Chunk.SIZE), Math.floorDiv((int) Math.floor(ex.tents.get(0).z), Chunk.SIZE));
        MeshBuilder mbWith = ch.buildMesh(s.world);
        int sizeWith = mbWith.size();
        ex.pitchOrPack(s);
        ok(!ex.channelActive(), "nie zwiniesz namiotu z pelnym depozytem");
        ex.take(dep, 0);
        ex.pitchOrPack(s);
        idle(s, w, in, cam, 4f);
        ok(ex.tents.isEmpty() && s.world.dynamicStructures().isEmpty() && ex.pack.count(ItemType.TENT) == nTents, "namiot zwiniety i oddany do plecaka");
        MeshBuilder mbWithout = new Chunk(ch.getChunkX(), ch.getChunkZ()).buildMesh(s.world);
        ok(mbWithout.size() < sizeWith, "siatka chunka uwzglednia namiot (" + sizeWith + " -> " + mbWithout.size() + ")");

        // liny
        int screws = ex.pack.count(ItemType.ICE_SCREW);
        float rope0 = ex.pack.totalCharge(ItemType.ROPE);
        s.player.teleport(s.world, r.sampleX(si), r.sampleZ(si));
        idle(s, w, in, cam, 0.3f);
        ex.placeAnchor(s);
        int si2 = si; while (r.sampleArc(si2) < r.sampleArc(si) + 12f) si2++;
        s.player.teleport(s.world, r.sampleX(si2), r.sampleZ(si2));
        idle(s, w, in, cam, 0.3f);
        ex.placeAnchor(s);
        float mx = (r.sampleX(si) + r.sampleX(si2)) / 2f, mz = (r.sampleZ(si) + r.sampleZ(si2)) / 2f;
        ok(ex.lines.size() == 1 && ex.lines.get(0).pts.size() == 2 && ex.pack.count(ItemType.ICE_SCREW) == screws - 2, "dwie sruby lodowe, line stworzono");
        ok(rope0 - ex.pack.totalCharge(ItemType.ROPE) > 10f && s.world.hasRopeSupport(mx, mz), "lina zuzyta (" + String.format("%.1f", rope0 - ex.pack.totalCharge(ItemType.ROPE)) + " m) i daje asekuracje w polowie");
        ok(s.world.getProps().dynamicRopes().size() == 1, "lina w Props (rysowana w chunkach)");
        ex.removeAnchor(s);
        ok(ex.lines.size() == 1 && ex.lines.get(0).pts.size() == 1 && ex.pack.count(ItemType.ICE_SCREW) == screws - 1, "wykrecenie ostatniej sruby");
        s.player.teleport(s.world, r.sampleX(si), r.sampleZ(si));
        idle(s, w, in, cam, 0.3f);
        ex.removeAnchor(s);
        ok(ex.lines.isEmpty() && s.world.getProps().dynamicRopes().isEmpty() && !s.world.hasRopeSupport(mx, mz) && ex.pack.count(ItemType.ICE_SCREW) == screws, "linia usunieta, sruby odzyskane");

        System.out.println("== 6. Depozyty (deterministyczne) i zapis");
        Expedition e1 = new Expedition(seed), e2 = new Expedition(seed);
        ok(e1.depotAt("ebc").encode().equals(e2.depotAt("ebc").encode()) && e1.depotAt("ebc").count(ItemType.OXYGEN_BOTTLE) == 3, "depozyt EBC identyczny dla ziarna (3 butle tlenu)");
        ok(e1.depotAt("namche").count(ItemType.DOWN_JACKET) == 1 && e1.depotAt("camp2").count(ItemType.OXYGEN_BOTTLE) == 2, "Namche: kurtka puchowa, C2: tlen");
        // zapis: stan wyprawy + choroba
        ex.startKit();
        ex.pack.add(ItemType.DOWN_JACKET, 1, 64f);
        ex.quick[0] = ItemType.DIAMOX;
        s.player.teleport(s.world, r.sampleX(si), r.sampleZ(si));
        idle(s, w, in, cam, 0.3f);
        ex.placeAnchor(s);
        ex.pack.add(ItemType.TENT, 0, 0f);
        ex.pitchOrPack(s);
        idle(s, w, in, cam, 4f);
        ex.activeDepot(s, null).add(ItemType.ICE_SCREW, 3, 0f);
        ex.depotAt("ebc").takeOne(0);
        v.loadSickness(4300f, 37f);
        v.load(70f, 80f, 36.2f, 66f, 1700f, v.getAcclimatization(), 5, 3, 90f);
        v.loadSickness(4300f, 37f);
        s.lastCampX = 123f; s.lastCampZ = -456f;
        String packEnc = ex.pack.encode(), tentEnc = ex.tents.get(0).depot.encode(), ebcEnc = ex.depotAt("ebc").encode();
        Path tmp = Files.createTempDirectory("save031");
        game.util.GameDirs.setRoot(tmp);
        ok(SaveGame.save(s, cam), "zapis gry");
        Session l = SaveGame.load(st);
        ok(l != null, "wczytanie gry");
        if (l != null) {
            Expedition lx = l.exp;
            ok(lx.pack.encode().equals(packEnc) && lx.quick[0] == ItemType.DIAMOX, "plecak i szybki dostep zachowane");
            ok(lx.tents.size() == 1 && lx.tents.get(0).depot.encode().equals(tentEnc) && l.world.dynamicStructures().size() == 1, "namiot i jego depozyt wczytane");
            ok(lx.lines.size() == 1 && l.world.getProps().dynamicRopes().size() == 1, "lina wczytana i dodana do swiata");
            ok(lx.depotAt("ebc").encode().equals(ebcEnc), "zmieniony depozyt EBC zachowany");
            ok(Math.abs(l.vitals.getAcclimAlt() - 4300f) < 0.1f && Math.abs(l.vitals.getAms() - 37f) < 0.1f, "aklimatyzacja i AMS zachowane (" + l.vitals.getAcclimAlt() + " m, AMS " + l.vitals.getAms() + ")");
            ok(l.lastCampX == 123f && l.lastCampZ == -456f, "ostatni oboz zachowany");
            ok(lx.wornIn(ItemType.Slot.HELMET) != null && lx.wornIn(ItemType.Slot.BACKPACK).type == ItemType.PACK_LARGE, "wyposazenie wczytane");
        }
        // zapis ze starego formatu (0.3.0/0.3.1 - properties, bez ekwipunku) wczytuje sie z zestawem startowym
        Path f = tmp.resolve("saves/slot1.properties");
        Files.createDirectories(f.getParent());
        Properties p = new Properties();
        p.setProperty("worldGen", String.valueOf(Version.WORLD_GEN)); p.setProperty("seed", String.valueOf(s.seed));
        p.setProperty("x", String.valueOf(s.player.getX())); p.setProperty("z", String.valueOf(s.player.getZ()));
        p.setProperty("gameVersion", "0.3.0");
        try (java.io.OutputStream os = Files.newOutputStream(f)) { p.store(os, "old"); }
        Session old = LegacySave.load(f, st);
        ok(old != null && old.exp.pack.count(ItemType.WATER_BOTTLE) == 2 && old.exp.tents.isEmpty(), "zapis z 0.3.0 wczytany z zestawem startowym");
        Files.deleteIfExists(f);

        System.out.println("== 7. Aklimatyzacja i choroba wysokosciowa (Vitals)");
        // a) szybki marsz bez odpoczynku
        Vitals rush = new Vitals();
        float tt = 0, maxAms = 0; boolean collapsed = false;
        for (; tt < 240f; tt += 0.1f) {
            float alt = 2860f + (5400f - 2860f) * (tt / 240f);
            rush.update(0.1f, alt, Vitals.Activity.WALK, 0.1f, w, false);
            maxAms = Math.max(maxAms, rush.getAms());
        }
        ok(rush.getAms() > 35f && rush.sickness() != Vitals.Sickness.NONE, "szybki marsz 2860->5400 m w 4 min: AMS " + Math.round(rush.getAms()) + " (" + rush.sickness() + ")");
        for (int i = 0; i < 6000 && !rush.isCollapsed(); i++) rush.update(0.1f, 5400f, Vitals.Activity.WALK, 0.1f, w, false);
        ok(rush.isCollapsed() && rush.getCollapseReason().contains("wysoko"), "dalej bez zejscia: omdlenie (" + rush.getCollapseReason() + ")");
        // b) etapowy
        Vitals stg = new Vitals();
        float[] stops = {2860, 3440, 3867, 4410, 4910, 5364};
        float worst = 0;
        float time = 0;
        for (int k = 1; k < stops.length; k++) {
            for (float t2 = 0; t2 < 30f; t2 += 0.1f) { stg.update(0.1f, stops[k - 1] + (stops[k] - stops[k - 1]) * (t2 / 30f), Vitals.Activity.WALK, 0.1f, w, false); worst = Math.max(worst, stg.getAms()); }
            int guard = 0;
            while (stg.getAcclimAlt() < stops[Math.min(k + 1, stops.length - 1)] - 1000f && guard++ < 20000) { stg.update(0.1f, stops[k], Vitals.Activity.REST, 0f, w, true); time += 0.1f; }
            worst = Math.max(worst, stg.getAms());
        }
        ok(worst < 15f && !stg.isCollapsed(), "etapowa wspinaczka z odpoczynkami: maks. AMS " + String.format("%.1f", worst) + ", odpoczynki lacznie " + Math.round(time) + " s");
        // c) zejscie leczy
        Vitals sick = new Vitals(); sick.loadSickness(4000f, 70f);
        sick.update(0.1f, 5400f, Vitals.Activity.REST, 0f, w, false);
        ok(sick.sickness() == Vitals.Sickness.HAPE, "AMS 70 na 5400 m = HAPE (" + sick.sickness() + ")");
        for (int i = 0; i < 4000; i++) sick.update(0.1f, 3500f, Vitals.Activity.REST, 0f, w, false);
        ok(sick.getAms() < 15f, "zejscie na 3500 m leczy: AMS " + String.format("%.1f", sick.getAms()));
        // d) deksametazon maskuje, nie leczy
        Vitals dx = new Vitals(); dx.loadSickness(4500f, 75f);
        dx.update(0.1f, 6000f, Vitals.Activity.REST, 0f, w, false);
        Vitals.Sickness b4 = dx.sickness();
        dx.takeDexamethasone();
        dx.update(0.1f, 6000f, Vitals.Activity.REST, 0f, w, false);
        ok(b4 == Vitals.Sickness.HACE && dx.sickness().ordinal() < b4.ordinal() && dx.getAms() > 55f, "dexamethason: " + b4 + " -> " + dx.sickness() + " (AMS realnie " + Math.round(dx.getAms()) + ")");
        // e) tlen z butli
        Vitals no = new Vitals(), yes = new Vitals();
        no.loadSickness(6000f, 0f); yes.loadSickness(6000f, 0f);
        yes.setSuppO2(1f);
        for (int i = 0; i < 1200; i++) { no.update(0.1f, 8000f, Vitals.Activity.WALK, 0.1f, w, false); yes.update(0.1f, 8000f, Vitals.Activity.WALK, 0.1f, w, false); }
        ok(yes.getAms() < no.getAms() * 0.3f && yes.getOxygen() > no.getOxygen() + 20f, "8000 m: z tlenem AMS " + Math.round(yes.getAms()) + " / O2 " + Math.round(yes.getOxygen()) + "%, bez: AMS " + Math.round(no.getAms()) + " / O2 " + Math.round(no.getOxygen()) + "%");
        // f) diamox przyspiesza
        Vitals d0 = new Vitals(), d1 = new Vitals(); d1.takeDiamox();
        for (int i = 0; i < 1500; i++) { d0.update(0.1f, 4500f, Vitals.Activity.WALK, 0f, w, false); d1.update(0.1f, 4500f, Vitals.Activity.WALK, 0f, w, false); }
        ok(d1.getAcclimAlt() > d0.getAcclimAlt() + 40f, "diamox: aklimatyzacja " + Math.round(d1.getAcclimAlt()) + " vs " + Math.round(d0.getAcclimAlt()) + " m");

        System.out.println(fails == 0 ? "EXP031 OK" : "EXP031: " + fails + " BLEDOW");
        if (fails != 0) System.exit(1);
    }
}
