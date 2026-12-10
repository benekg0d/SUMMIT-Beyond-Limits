package game;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;
import javax.imageio.ImageIO;

public class UiPreview {
    public static void main(String[] a) throws Exception {
        Lang.load("pl");
        long seed = 42;
        int W = a.length > 0 ? Integer.parseInt(a[0]) : 1280, H = a.length > 1 ? Integer.parseInt(a[1]) : 720;
        Settings st = new Settings();
        Session s = new Session(seed, st, Float.NaN, Float.NaN);
        EverestRegion r = s.world.getGenerator().region();
        Weather w = s.weather;
        Camera cam = new Camera();
        SoftUi ui = new SoftUi(W, H);

        // ikony PNG -> fikcyjne tekstury
        Field ft = ItemIcons.class.getDeclaredField("TEX"); ft.setAccessible(true);
        Field ff = ItemIcons.class.getDeclaredField("FILES"); ff.setAccessible(true);
        @SuppressWarnings("unchecked") Map<ItemType, Texture> tex = (Map<ItemType, Texture>) ft.get(null);
        @SuppressWarnings("unchecked") Map<ItemType, String> files = (Map<ItemType, String>) ff.get(null);
        Constructor<Texture> tc = Texture.class.getDeclaredConstructor(int.class, int.class, int.class);
        tc.setAccessible(true);
        for (Map.Entry<ItemType, String> e : files.entrySet()) {
            File f = new File("w2/SUMMIT Beyond Limits/src/main/resources/game/icons/" + e.getValue() + ".png");
            BufferedImage bi = ImageIO.read(f);
            Texture t = tc.newInstance(1, bi.getWidth(), bi.getHeight());
            tex.put(e.getKey(), t);
            SoftUi.images.put(t, bi);
        }

        Field fu = UiAssets.class.getDeclaredField("TEX"); fu.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String, Texture> utex = (Map<String, Texture>) fu.get(null);
        for (String n : new String[]{"stat_condition", "stat_temp", "stat_oxygen", "stat_hydration", "stat_hunger", "stat_stamina"}) {
            BufferedImage bi = ImageIO.read(new File("w2/SUMMIT Beyond Limits/src/main/resources/game/ui/" + n + ".png"));
            Texture t = tc.newInstance(1, bi.getWidth(), bi.getHeight());
            utex.put(n, t);
            SoftUi.images.put(t, bi);
        }
        // pozycja: miedzy Dingboche a Lobuche, na szlaku
        int n = r.sampleCount();
        int idx = (int) (n * 0.55f);
        s.player.teleport(s.world, r.sampleX(idx), r.sampleZ(idx));
        Input in = new Input(1L);
        for (int i = 0; i < 20; i++) { s.player.update(1f / 30f, in, cam, s.world, w, s.vitals); s.exp.update(1f / 30f, s, w); }
        s.vitals.load(78f, 66f, 36.1f, 52f, 1500f, 0.4f, 5, 3, 70f);
        s.vitals.loadSickness(4700f, 22f);
        s.exp.quick[0] = ItemType.WATER_BOTTLE;
        for (int i = 0; i < s.trail.size(); i++) {}
        Hud hud = new Hud();
        Runnable toasts = () -> {
        hud.toast(Hud.Kind.SUCCESS, "Misja ukończona", "Dostarczono zaopatrzenie do obozu C1.");
        hud.toast(Hud.Kind.WARN, "Załamanie pogody", "Silny wiatr i opady śniegu za 15 min.");
        hud.toast(Hud.Kind.ERROR, "Ostrzeżenie: choroba wysokościowa", "Spada poziom tlenu. Zejdź na niższą wysokość!");
        hud.toast(Hud.Kind.INFO, "Nowy cel misji", "Dotrzyj do obozu C2 (6400 m).");
        };
        cam.setAngles(35f, 0f);
        for (int i = 0; i < 30; i++) hud.draw(new SoftUi(W, H), s, cam, st, 0.5f, null);   // historia wysokosci i tempo
        ui.g.setColor(new java.awt.Color(60, 80, 100)); ui.g.fillRect(0, 0, W, H);
        toasts.run();
        hud.draw(ui, s, cam, st, 0.016f, null);
        ImageIO.write(ui.img, "png", new File("/home/claude/mock/preview_hud_" + W + ".png"));

        SoftUi ui2 = new SoftUi(W, H);
        ui2.g.setColor(new java.awt.Color(60, 80, 100)); ui2.g.fillRect(0, 0, W, H);
        hud.draw(ui2, s, cam, st, 0f, null);
        InventoryScreen inv = new InventoryScreen();
        inv.reset();
        inv.update(0.016f, in, 300f, 300f, W, H, s, w);
        inv.draw(ui2, s, w, 300f, 300f);
        ImageIO.write(ui2.img, "png", new File("/home/claude/mock/preview_inv_" + W + ".png"));

        SoftUi ui3 = new SoftUi(W, H);
        ui3.g.setColor(new java.awt.Color(60, 80, 100)); ui3.g.fillRect(0, 0, W, H);
        MapScreen map = new MapScreen();
        map.open();
        map.draw(ui3, s, 35f, 300f, 300f);
        ImageIO.write(ui3.img, "png", new File("/home/claude/mock/preview_map_" + W + ".png"));
        System.out.println("OK");
    }
}
