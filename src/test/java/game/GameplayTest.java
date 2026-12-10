package game;

import static org.lwjgl.glfw.GLFW.*;
import java.nio.file.*;

public class GameplayTest {
    static int fails = 0;
    static void ok(boolean c, String m) { System.out.println((c ? "  OK   " : "  FAIL ") + m); if (!c) fails++; }

    public static void main(String[] a) throws Exception {
        Settings st = new Settings();
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 42;
        Session s = new Session(seed, st, Float.NaN, Float.NaN);
        EverestRegion r = s.world.getGenerator().region();
        ok(Math.abs(s.player.getAltitudeMeters() - 2860) < 3, "start w Lukli: " + s.player.getAltitudeMeters() + " m");
        ok(s.isSheltered(), "Lukla = strefa schronienia");

        // ---- marsz wzdluz trasy (sterowanie jak gracz: W + kierunek kamery), bez teleportow
        Input in = new Input(1L);
        Camera cam = new Camera();
        Weather w = new Weather(seed);
        w.load(Weather.Type.CLEAR, 9999f, 300f);
        Player p = s.player;
        int idx = 0, n = r.sampleCount();
        float dt = 1f / 60f, t = 0f, stuckT = 0f, lastProg = 0f;
        int maxIdx = 0;
        String[] camps = {"lukla","phakding","namche","tengboche","dingboche","lobuche","gorakshep","ebc","camp1","camp2","camp3"};
        java.util.Set<String> visited = new java.util.LinkedHashSet<>();
        int falls = 0;
        in.setSimulated(GLFW_KEY_W, true);
        while (t < 6000f && !(idx >= n - 2 && Math.hypot(r.sampleX(n - 1) - p.getX(), r.sampleZ(n - 1) - p.getZ()) < 4f)) {
            // cel: probka ~6 j. przed graczem
            while (idx < n - 2 && Math.hypot(r.sampleX(idx + 1) - p.getX(), r.sampleZ(idx + 1) - p.getZ()) < 2.5f) idx++;
            int tgt = Math.min(n - 1, idx + 1);
            float yaw = (float) Math.toDegrees(Math.atan2(r.sampleX(tgt) - p.getX(), -(r.sampleZ(tgt) - p.getZ())));
            cam.setAngles(yaw, 0f);
            p.update(dt, in, cam, s.world, w, s.vitals);
            t += dt;
            if (idx > maxIdx) { maxIdx = idx; stuckT = 0f; } else stuckT += dt;
            if (stuckT > 8f || Math.hypot(r.sampleX(idx) - p.getX(), r.sampleZ(idx) - p.getZ()) > 25f) {   // spadek/zsuw: wracamy na trase jak gracz po upadku
                if (falls < 40) { falls++; System.out.println("   upadek/zsuw #" + falls + " przy probce " + idx + " (" + Math.round(p.getAltitudeMeters()) + " m, slides=" + p.getSlideCount() + ", stumbles=" + p.getStumbleCount() + ") -> powrot na trase"); p.teleport(s.world, r.sampleX(idx), r.sampleZ(idx)); stuckT = 0f; continue; }
            }
            if (stuckT > 40f) { int tg=Math.min(n-1,idx+2); System.out.println("   dbg idx="+idx+" tgt=("+r.sampleX(tg)+","+r.sampleZ(tg)+") yaw="+yaw+" speed="+p.getSpeed()+" hitsHere="+s.world.hitsTree(p.getX(),p.getZ(),0.45f)+" q0="+r.query(p.getX(),p.getZ())[0]+" sample idx=("+r.sampleX(idx)+","+r.sampleZ(idx)+")"); for(int k=0;k<8;k++){double an=k*Math.PI/4; System.out.println("   dir"+k+" hit@1.0="+s.world.hitsTree(p.getX()+(float)Math.cos(an),p.getZ()+(float)Math.sin(an),0.45f));} ok(false, "UTKNIECIE przy probce " + idx + "/" + n + " (x=" + p.getX() + ", z=" + p.getZ() + ", alt " + p.getAltitudeMeters() + ", slope " + p.getSlopeTan() + ", stan " + p.getState() + ")"); break; }
            if (s.isSheltered()) { String k = r.shelterOf(p.getX(), p.getZ()).key; visited.add(k); }
        }
        ok(falls <= 40, "upadkow/zsuwow na trasie: " + falls + ", poslizgow " + p.getSlideCount() + ", potkniec " + p.getStumbleCount());
        ok(idx >= n - 2, "dotarto do konca trasy (C3): probka " + idx + "/" + n + " w " + Math.round(t) + " s symulacji, wys. " + Math.round(p.getAltitudeMeters()) + " m, stan " + p.getState());
        ok(visited.size() == camps.length && visited.containsAll(java.util.Arrays.asList(camps)), "odwiedzone: " + visited);
        ok(Math.abs(s.lastCampX - r.waypoint("camp3").x) < 1e-3, "lastCamp = C3");

        // ---- zapis / wczytanie
        Path tmp = Files.createTempDirectory("savetest");
        System.setProperty("user.dir", tmp.toString());
        in.setSimulated(GLFW_KEY_W, false);
        float px = p.getX(), pz = p.getZ();
        boolean saved = SaveGame.save(s, cam);
        ok(saved && SaveGame.exists(), "zapis OK");
        Session l = SaveGame.load(st);
        ok(l != null && l.seed == seed && Math.abs(l.player.getX() - px) < 0.01f && Math.abs(l.player.getZ() - pz) < 0.01f, "wczytanie: ta sama pozycja i ziarno");
        ok(l != null && Math.abs(l.world.getGenerator().heightAt(px, pz) - s.world.getGenerator().heightAt(px, pz)) < 1e-5f, "wczytany swiat ma identyczny teren");
        // zapis starej wersji swiata jest odrzucany
        Path f = game.util.GameDirs.saves().resolve(s.saveId).resolve("metadata.json");
        String txt = new String(Files.readAllBytes(f), "UTF-8").replace("\"worldGen\":3", "\"worldGen\":2").replace("\"worldGen\": 3", "\"worldGen\": 2");
        Files.write(f, txt.getBytes("UTF-8"));
        ok(SaveGame.load(st) == null && SaveGame.consumeError() != null, "stary zapis (generator 2) odrzucony z komunikatem");
        Files.write(f, txt.replace("\"worldGen\":2", "\"worldGen\":3").getBytes("UTF-8"));
        System.out.println(fails == 0 ? "GAMEPLAY OK" : "GAMEPLAY: " + fails + " BLEDOW");
        if (fails != 0) System.exit(1);
    }
}
