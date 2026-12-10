package game;

import game.save.SaveStore;
import game.save.Thumbnail;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.io.File;

/**
 * Programowy podglad interfejsu do PNG bez OpenGL (Java2D, {@link SoftUi}) - tylko narzedzie deweloperskie.
 * Kompilacja razem z klasami gry i atrapa LWJGL; uruchomienie:
 * {@code java -Dsummit.home=TMP -cp ... game.UiPreview KATALOG_WYJSCIA [szer] [wys]}.
 * <p>0.3.4: ekwipunek (przeciaganie, przyciski dzielenia/sortowania, liczniki zakladek) po polsku i rosyjsku,
 * lista zapisow z miniatura, HUD po rosyjsku (cyrylica z czcionki zapasowej).
 */
public class UiPreview {

    static SoftUi canvas(int w, int h) {
        SoftUi ui = new SoftUi(w, h);
        ui.g.setColor(new Color(60, 80, 100));
        ui.g.fillRect(0, 0, w, h);
        return ui;
    }

    /** Syntetyczna "klatka" do miniatury: niebo, sylwetka gor, snieg (RGBA od dolu jak glReadPixels). */
    static byte[] fakeFrame(int w, int h) {
        byte[] b = new byte[w * h * 4];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int top = h - 1 - y;                         // wiersz od gory
                double ridge = h * (0.45 + 0.18 * Math.sin(x * 0.011) + 0.08 * Math.sin(x * 0.037 + 1.3) - 0.25 * Math.exp(-Math.pow((x - w * 0.62) / (w * 0.08), 2)));
                int r, g, bl;
                if (top < ridge) { double t = top / ridge; r = (int) (60 + 90 * t); g = (int) (110 + 90 * t); bl = (int) (190 + 50 * t); }
                else { double t = (top - ridge) / Math.max(1, h - ridge); r = (int) (235 - 70 * t); g = (int) (240 - 60 * t); bl = (int) (250 - 40 * t); }
                int i = (y * w + x) * 4;
                b[i] = (byte) r; b[i + 1] = (byte) g; b[i + 2] = (byte) bl; b[i + 3] = (byte) 255;
            }
        }
        return b;
    }

    public static void main(String[] a) throws Exception {
        File outDir = new File(a.length > 0 ? a[0] : "ui_preview");
        outDir.mkdirs();
        int W = a.length > 1 ? Integer.parseInt(a[1]) : 1280, H = a.length > 2 ? Integer.parseInt(a[2]) : 720;
        game.util.GameDirs.ensure();
        game.modding.Bootstrap.init(false);
        Settings st = new Settings();
        Session s = new Session(42L, st, Float.NaN, Float.NaN);
        Weather w = s.weather;
        Camera cam = new Camera();
        Input in = new Input(1L);
        cam.setAngles(35f, 0f);

        // depozyt w Lukli (strefa obozu) + przedmioty do pokazania liczników i dzielenia
        s.exp.pack.add(game.items.ItemType.DRIED_MEAL, 3, 0f);
        s.exp.pack.add(game.items.ItemType.OXYGEN_BOTTLE, 1, 80f);

        for (String lang : new String[]{"pl", "ru"}) {
            Lang.load(lang);
            InventoryScreen inv = new InventoryScreen();
            inv.reset();
            inv.setDepotTab(false);
            float mx = 0, my = 0;
            inv.update(0.016f, in, mx, my, W, H, s, w);       // uklad
            // zaznacz batony (dzielenie) i pokaz przeciaganie czekolady na pasek szybkiego dostepu
            int bars = -1, choc = -1;
            for (int i = 0; i < s.exp.pack.size(); i++) {
                Stack x = s.exp.pack.get(i);
                if (x != null && x.type == game.items.ItemType.ENERGY_BAR) bars = i;
                if (x != null && x.type == game.items.ItemType.CHOCOLATE) choc = i;
            }
            java.lang.reflect.Field fz = InventoryScreen.class.getDeclaredField("selZone"); fz.setAccessible(true);
            java.lang.reflect.Field fi = InventoryScreen.class.getDeclaredField("selIdx"); fi.setAccessible(true);
            fz.set(inv, InventoryActions.Zone.PACK);
            fi.set(inv, bars);
            inv.previewDrag(InventoryActions.Zone.PACK, choc);
            java.lang.reflect.Field fq = InventoryScreen.class.getDeclaredField("quickR"); fq.setAccessible(true);
            float[][] qr = (float[][]) fq.get(inv);
            float dx = qr[2][0] + qr[2][2] * 0.6f, dy = qr[2][1] + qr[2][3] * 0.5f;
            SoftUi ui = canvas(W, H);
            inv.draw(ui, s, w, dx, dy);
            ImageIO.write(ui.img, "png", new File(outDir, "inventory_" + lang + "_" + W + ".png"));

            SoftUi hudUi = canvas(W, H);
            Hud hud = new Hud();
            hud.toast(Hud.Kind.INFO, Lang.t("toast.autosave"), "");
            hud.draw(hudUi, s, cam, st, 0.016f, null);
            ImageIO.write(hudUi.img, "png", new File(outDir, "hud_" + lang + "_" + W + ".png"));
        }

        // lista zapisow z miniatura
        Lang.load("pl");
        s.thumbnail = Thumbnail.downscale(fakeFrame(1280, 720), 1280, 720, Thumbnail.W, Thumbnail.H);
        s.saveName = "Wyprawa na Lhotse";
        if (!SaveGame.save(s, cam)) throw new IllegalStateException("zapis nieudany");
        Menu menu = new Menu(st, new Assets());
        menu.setViewport(W, H);
        menu.show(Menu.Screen.MAIN, false);
        java.lang.reflect.Method goTo = Menu.class.getDeclaredMethod("goTo", Menu.Screen.class); goTo.setAccessible(true);
        java.lang.reflect.Method refresh = Menu.class.getDeclaredMethod("refreshSaves"); refresh.setAccessible(true);
        refresh.invoke(menu);
        goTo.invoke(menu, Menu.Screen.SAVES);
        SoftUi mui = canvas(W, H);
        for (int i = 0; i < 40; i++) menu.update(0.05f, in, -1f, -1f);
        menu.draw(mui);
        ImageIO.write(mui.img, "png", new File(outDir, "saves_" + W + ".png"));
        System.out.println("Zapisy: " + SaveStore.list().size() + ", miniatura: " + SaveStore.list().get(0).hasThumbnail);
        System.out.println("OK -> " + outDir.getAbsolutePath());
    }
}
