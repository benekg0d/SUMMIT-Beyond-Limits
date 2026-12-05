package game;

import java.util.ArrayList;
import java.util.List;

/**
 * HUD wspinacza: kompas, wysokosc, wytrzymalosc, tlen, temperatura ciala, nawodnienie, kalorie,
 * pogoda, predkosc wiatru, GPS (mapa topograficzna) i status wspinaczki.
 */
public class Hud {

    // paleta
    private static final int PANEL = Ui.argb(150, 8, 14, 22);
    private static final int PANEL_EDGE = Ui.argb(90, 190, 215, 240);
    private static final int TEXT = Ui.argb(255, 236, 242, 248);
    private static final int DIM = Ui.argb(255, 150, 165, 182);
    private static final int GOOD = Ui.argb(255, 110, 215, 130);
    private static final int WARN = Ui.argb(255, 245, 190, 70);
    private static final int BAD = Ui.argb(255, 240, 85, 75);
    private static final int ACCENT = Ui.argb(255, 120, 190, 255);

    private static final int MAP_N = 37;
    private static final float MAP_CELL = 12f;
    private static final float MAP_SIZE = 170f;


    private final float[][] mapH = new float[MAP_N + 2][MAP_N + 2];
    private int mapAx = Integer.MIN_VALUE, mapAz = Integer.MIN_VALUE;
    private World mapWorld;

    private final List<String> toasts = new ArrayList<>();
    private final List<Float> toastLife = new ArrayList<>();
    private float time;

    public void toast(String text) {
        toasts.add(text);
        toastLife.add(3.6f);
        if (toasts.size() > 4) { toasts.remove(0); toastLife.remove(0); }
    }

    public void clearToasts() {
        toasts.clear();
        toastLife.clear();
    }

    // ============================================================ glowna metoda

    public void draw(Ui ui, Session s, Camera cam, Settings st, float dt, float fps, int chunks) {
        time += dt;
        Weather w = s.weather;
        Vitals v = s.vitals;
        Player p = s.player;
        float alt = p.getAltitudeMeters();

        compass(ui, cam.getYaw());
        crosshair(ui);
        altitude(ui, 16, 16, alt);
        weather(ui, 16, 92, w, alt);
        wind(ui, 16, 164, w, cam.getYaw());
        gps(ui, s, cam.getYaw());
        vitals(ui, 16, ui.vh() - 16 - 168, v);
        climbing(ui, ui.vw() / 2f - 170f, ui.vh() - 16 - 74, p, v, w);
        supplies(ui, ui.vw() - 16, ui.vh() - 16 - 22, v, s);
        toasts(ui, dt);

        if (st.showDebug) debug(ui, s, fps, chunks);
    }

    // ============================================================ elementy

    private void panel(Ui ui, float x, float y, float w, float h) {
        ui.rect(x, y, w, h, PANEL);
        ui.rectOutline(x, y, w, h, 1f, PANEL_EDGE);
    }

    private void crosshair(Ui ui) {
        float cx = ui.vw() / 2f, cy = ui.vh() / 2f;
        ui.disc(cx, cy, 2.2f, Ui.argb(200, 255, 255, 255));
    }

    // ---------------------------------------------------------- kompas

    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private void compass(Ui ui, float yaw) {
        float w = 420f, h = 34f;
        float x = ui.vw() / 2f - w / 2f, y = 12f;
        panel(ui, x, y, w, h);
        float cx = ui.vw() / 2f;
        float range = 70f;                       // stopni po kazdej stronie
        float pxPerDeg = (w / 2f) / range;

        int start = (int) Math.floor((yaw - range) / 5f) * 5;
        for (int d = start; d <= yaw + range; d += 5) {
            float off = d - yaw;
            float px = cx + off * pxPerDeg;
            float fade = 1f - Math.abs(off) / range;
            if (fade <= 0f) continue;
            int deg = ((d % 360) + 360) % 360;
            boolean major = deg % 15 == 0;
            float th = major ? 10f : 5f;
            ui.rect(px - 0.5f, y + h - th - 2f, 1f, th, Ui.withAlpha(TEXT, fade * (major ? 0.9f : 0.5f)));
            if (deg % 45 == 0) {
                String label = DIRS[deg / 45];
                int col = deg == 0 ? BAD : TEXT;
                ui.textCentered(label, px, y + 3f, 15f, Ui.withAlpha(col, fade));
            } else if (deg % 15 == 0) {
                ui.textCentered(String.valueOf(deg), px, y + 6f, 10f, Ui.withAlpha(DIM, fade));
            }
        }
        // znacznik srodka i odczyt
        ui.triangle(cx - 5f, y + h + 8f, cx + 5f, y + h + 8f, cx, y + h, ACCENT);
        int heading = Math.round(((yaw % 360) + 360) % 360) % 360;
        ui.textCentered(String.format("%03d°  %s", heading, DIRS[Math.round(heading / 45f) % 8]),
                cx, y + h + 8f, 13f, TEXT);
    }

    // ---------------------------------------------------------- wysokosc

    private static String fmtInt(int n) {
        String s = String.valueOf(Math.abs(n));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) sb.append(' ');
            sb.append(s.charAt(i));
        }
        return (n < 0 ? "-" : "") + sb;
    }

    private void altitude(Ui ui, float x, float y, float alt) {
        float w = 200f, h = 68f;
        panel(ui, x, y, w, h);
        ui.text("WYSOKOŚĆ", x + 10f, y + 6f, 11f, DIM);
        ui.textShadow(fmtInt(Math.round(alt)) + " m", x + 10f, y + 20f, 30f, TEXT);
        // pasek: 3500 m -> 8849 m (Everest)
        float t = Math.max(0f, Math.min(1f, (alt - 3500f) / (8849f - 3500f)));
        ui.rect(x + 10f, y + h - 12f, w - 20f, 4f, Ui.argb(120, 255, 255, 255));
        ui.rect(x + 10f, y + h - 12f, (w - 20f) * t, 4f, Ui.lerp(ACCENT, BAD, t));
        float pressure = 1013.25f * (float) Math.exp(-alt / 8434f);
        ui.textRight(Math.round(pressure) + " hPa", x + w - 10f, y + 8f, 11f, DIM);
    }

    // ---------------------------------------------------------- pogoda

    private void weather(Ui ui, float x, float y, Weather w, float alt) {
        float pw = 200f, ph = 62f;
        panel(ui, x, y, pw, ph);
        weatherIcon(ui, x + 30f, y + ph / 2f, w.getType());
        ui.text("POGODA", x + 58f, y + 6f, 11f, DIM);
        ui.textShadow(w.getType().label, x + 58f, y + 19f, 15f, TEXT);
        int t = Math.round(w.ambientC(alt));
        int f = Math.round(w.feelsLikeC(alt));
        ui.text(t + "°C  (odcz. " + f + "°C)", x + 58f, y + 40f, 12f, f < -15 ? BAD : (f < 0 ? WARN : TEXT));
    }

    private void weatherIcon(Ui ui, float cx, float cy, Weather.Type type) {
        int cloud = Ui.argb(255, 205, 215, 228);
        int dark = Ui.argb(255, 150, 160, 176);
        switch (type) {
            case CLEAR: {
                int sun = Ui.argb(255, 255, 214, 90);
                ui.disc(cx, cy, 8f, sun);
                for (int i = 0; i < 8; i++) {
                    float a = (float) (i * Math.PI / 4);
                    ui.line(cx + (float) Math.cos(a) * 11f, cy + (float) Math.sin(a) * 11f,
                            cx + (float) Math.cos(a) * 16f, cy + (float) Math.sin(a) * 16f, 2f, sun);
                }
                break;
            }
            case PARTLY:
                ui.disc(cx + 6f, cy - 6f, 7f, Ui.argb(255, 255, 214, 90));
                cloudShape(ui, cx - 2f, cy + 3f, cloud);
                break;
            case CLOUDY:
                cloudShape(ui, cx, cy, cloud);
                break;
            case SNOW:
                cloudShape(ui, cx, cy - 4f, dark);
                for (int i = -1; i <= 1; i++) ui.disc(cx + i * 8f, cy + 11f + (i == 0 ? 3f : 0f), 2f, Ui.argb(255, 255, 255, 255));
                break;
            default: // BLIZZARD
                cloudShape(ui, cx, cy - 5f, dark);
                for (int i = -1; i <= 1; i++) ui.line(cx + i * 8f, cy + 7f, cx + i * 8f - 6f, cy + 17f, 2f, Ui.argb(255, 255, 255, 255));
                break;
        }
    }

    private void cloudShape(Ui ui, float cx, float cy, int color) {
        ui.disc(cx - 7f, cy + 2f, 6f, color);
        ui.disc(cx + 1f, cy - 3f, 8f, color);
        ui.disc(cx + 9f, cy + 2f, 6f, color);
        ui.rect(cx - 7f, cy + 2f, 16f, 6f, color);
    }

    // ---------------------------------------------------------- wiatr

    private void wind(Ui ui, float x, float y, Weather w, float yaw) {
        float pw = 200f, ph = 62f;
        panel(ui, x, y, pw, ph);
        float cx = x + 30f, cy = y + ph / 2f;
        ui.arc(cx, cy, 20f, 1.5f, 0f, 360f, Ui.argb(110, 255, 255, 255));
        // strzalka wskazuje DOKAD wieje wiatr wzgledem kierunku patrzenia (gora = przed Toba)
        float toBearing = w.getWindFromDeg() + 180f;
        float rel = (float) Math.toRadians(toBearing - yaw);
        float dx = (float) Math.sin(rel), dy = -(float) Math.cos(rel);
        float px = -dy, py = dx;
        float tipX = cx + dx * 16f, tipY = cy + dy * 16f;
        float tailX = cx - dx * 14f, tailY = cy - dy * 14f;
        ui.line(tailX, tailY, tipX, tipY, 2.5f, ACCENT);
        ui.triangle(tipX + dx * 4f, tipY + dy * 4f, tipX - dx * 6f + px * 5f, tipY - dy * 6f + py * 5f,
                tipX - dx * 6f - px * 5f, tipY - dy * 6f - py * 5f, ACCENT);
        ui.text("WIATR", x + 58f, y + 6f, 11f, DIM);
        float kmh = w.getWindSpeedKmh();
        int col = kmh > 70f ? BAD : (kmh > 40f ? WARN : TEXT);
        ui.textShadow(Math.round(kmh) + " km/h", x + 58f, y + 19f, 18f, col);
        int from = Math.round(((w.getWindFromDeg() % 360) + 360) % 360);
        float ex = w.getExposure();
        String exposure = ex < 0.6f ? "osłonięty" : (ex > 1.2f ? "odsłonięty" : "");
        ui.text("z " + DIRS[Math.round(from / 45f) % 8] + "  (" + Math.round(w.getWindSpeedMs()) + " m/s)" + (exposure.isEmpty() ? "" : "  " + exposure),
                x + 58f, y + 41f, 12f, DIM);
    }

    // ---------------------------------------------------------- GPS

    private void gps(Ui ui, Session s, float yaw) {
        float x = ui.vw() - 16f - MAP_SIZE, y = 16f;
        float px = s.player.getX(), pz = s.player.getZ();
        refreshMap(s.world, px, pz);

        panel(ui, x - 4f, y - 4f, MAP_SIZE + 8f, MAP_SIZE + 30f);
        float cellPx = MAP_SIZE / (MAP_N - 1);
        float fracX = (px - mapAx * MAP_CELL) / MAP_CELL;
        float fracZ = (pz - mapAz * MAP_CELL) / MAP_CELL;
        float half = (MAP_N - 1) / 2f;
        float cx = x + MAP_SIZE / 2f, cy = y + MAP_SIZE / 2f;

        ui.rect(x, y, MAP_SIZE, MAP_SIZE, Ui.argb(255, 20, 28, 38));
        for (int i = 0; i < MAP_N; i++) {
            for (int j = 0; j < MAP_N; j++) {
                float h = mapH[i + 1][j + 1];
                float shade = 0.5f + (mapH[i][j] - mapH[i + 2][j + 2]) * 0.012f;
                shade = Math.max(0.25f, Math.min(1.15f, shade + 0.25f));
                int col = mapColor(h, shade);
                float rx = cx + ((i - half) - fracX) * cellPx;
                float ry = cy + ((j - half) - fracZ) * cellPx;
                // przyciecie do ramki mapy
                float x0 = Math.max(rx, x), y0 = Math.max(ry, y);
                float x1 = Math.min(rx + cellPx + 0.6f, x + MAP_SIZE), y1 = Math.min(ry + cellPx + 0.6f, y + MAP_SIZE);
                if (x1 > x0 && y1 > y0) ui.rect(x0, y0, x1 - x0, y1 - y0, col);
            }
        }

        // slad
        float pxPerUnit = cellPx / MAP_CELL;
        for (float[] t : s.trail) {
            float tx = cx + (t[0] - px) * pxPerUnit, ty = cy + (t[1] - pz) * pxPerUnit;
            if (tx > x + 2 && tx < x + MAP_SIZE - 2 && ty > y + 2 && ty < y + MAP_SIZE - 2) {
                ui.rect(tx - 1f, ty - 1f, 2f, 2f, Ui.argb(200, 255, 230, 120));
            }
        }

        // oboz bazowy (namiot) - przy krawedzi pokazujemy kierunek
        float bx = cx + (s.baseX - px) * pxPerUnit, by = cy + (s.baseZ - pz) * pxPerUnit;
        float m = MAP_SIZE / 2f - 6f;
        bx = Math.max(cx - m, Math.min(cx + m, bx));
        by = Math.max(cy - m, Math.min(cy + m, by));
        ui.triangle(bx - 4f, by + 3f, bx + 4f, by + 3f, bx, by - 5f, Ui.argb(255, 255, 140, 60));

        // gracz: stozek widzenia + strzalka
        float yr = (float) Math.toRadians(yaw);
        float dx = (float) Math.sin(yr), dy = -(float) Math.cos(yr);
        float ax = -dy, ay = dx;
        ui.triangle(cx, cy, cx + dx * 34f + ax * 18f, cy + dy * 34f + ay * 18f,
                cx + dx * 34f - ax * 18f, cy + dy * 34f - ay * 18f, Ui.argb(55, 255, 255, 255));
        ui.triangle(cx + dx * 8f, cy + dy * 8f, cx - dx * 5f + ax * 5f, cy - dy * 5f + ay * 5f,
                cx - dx * 5f - ax * 5f, cy - dy * 5f - ay * 5f, Ui.argb(255, 255, 70, 70));

        ui.rectOutline(x, y, MAP_SIZE, MAP_SIZE, 1f, PANEL_EDGE);
        ui.text("N", x + MAP_SIZE - 14f, y + 2f, 12f, BAD);
        ui.text("GPS", x + 4f, y + 2f, 11f, DIM);
        ui.textCentered(String.format("X %d   Z %d", Math.round(px), Math.round(pz)),
                x + MAP_SIZE / 2f, y + MAP_SIZE + 5f, 12f, TEXT);
    }

    private int mapColor(float h, float shade) {
        float r, g, b;
        // caly teren pokryty sniegiem/lodem: zimne odcienie, ciemniejszy blekit w dolinach i lodospadach
        if (h < 30f)       { r = 0.62f; g = 0.74f; b = 0.88f; }
        else if (h < 70f)  { r = 0.70f; g = 0.82f; b = 0.94f; }
        else if (h < 105f) { r = 0.78f; g = 0.87f; b = 0.97f; }
        else if (h < 180f) { r = 0.88f; g = 0.93f; b = 0.99f; }
        else               { r = 0.97f; g = 0.98f; b = 1.00f; }
        // poziomice co 20 jednostek
        if ((h % 20f) < 1.6f) { r *= 0.8f; g *= 0.8f; b *= 0.8f; }
        r = Math.min(1f, r * shade);
        g = Math.min(1f, g * shade);
        b = Math.min(1f, b * shade);
        return Ui.argb(255, (int) (r * 255), (int) (g * 255), (int) (b * 255));
    }

    private void refreshMap(World world, float px, float pz) {
        int ax = (int) Math.floor(px / MAP_CELL), az = (int) Math.floor(pz / MAP_CELL);
        if (ax == mapAx && az == mapAz && world == mapWorld) return;
        mapAx = ax;
        mapAz = az;
        mapWorld = world;
        WorldGenerator gen = world.getGenerator();
        int half = (MAP_N - 1) / 2;
        for (int i = 0; i < MAP_N + 2; i++) {
            for (int j = 0; j < MAP_N + 2; j++) {
                float wx = (ax + (i - 1) - half) * MAP_CELL;
                float wz = (az + (j - 1) - half) * MAP_CELL;
                mapH[i][j] = gen.heightAt(wx, wz);
            }
        }
    }

    // ---------------------------------------------------------- parametry zyciowe

    private void vitals(Ui ui, float x, float y, Vitals v) {
        float w = 270f, h = 168f;
        panel(ui, x, y, w, h);
        ui.text("PARAMETRY", x + 10f, y + 5f, 11f, DIM);
        float acc = v.getAcclimatization();
        ui.textRight("aklimatyzacja " + Math.round(acc * 100f) + "%", x + w - 10f, y + 6f, 10f, DIM);

        float rowY = y + 24f, step = 28f;
        bar(ui, x, rowY, w, "Wytrzymałość", v.getStamina() / 100f, Math.round(v.getStamina()) + "%",
                lowIsBad(v.getStamina() / 100f, 0.25f, 0.5f), v.isExhausted());
        bar(ui, x, rowY + step, w, "Tlen", v.getOxygen() / 100f, Math.round(v.getOxygen()) + "%",
                v.getOxygen() < 40f ? BAD : (v.getOxygen() < 65f ? WARN : ACCENT), v.getOxygen() < 30f);
        float tf = (v.getBodyTemp() - 30f) / 11f;
        float tc = v.getBodyTemp();
        int tcol = (tc < 34.5f || tc > 38.5f) ? BAD : ((tc < 35.8f || tc > 37.8f) ? WARN : GOOD);
        bar(ui, x, rowY + step * 2, w, "Temp. ciała", tf, String.format("%.1f°C", tc), tcol, tc < 34.5f || tc > 39f);
        bar(ui, x, rowY + step * 3, w, "Nawodnienie", v.getHydration() / 100f, Math.round(v.getHydration()) + "%",
                v.getHydration() < 15f ? BAD : (v.getHydration() < 35f ? WARN : Ui.argb(255, 90, 200, 235)), v.getHydration() < 8f);
        float cp = v.getCaloriesPct();
        bar(ui, x, rowY + step * 4, w, "Kalorie", cp / 100f, Math.round(v.getCalories()) + " kcal",
                cp < 8f ? BAD : (cp < 25f ? WARN : Ui.argb(255, 255, 160, 70)), cp < 4f);
    }

    private int lowIsBad(float f, float bad, float warn) {
        return f < bad ? BAD : (f < warn ? WARN : GOOD);
    }

    private void bar(Ui ui, float x, float y, float panelW, String label, float frac, String value, int color, boolean blink) {
        frac = Math.max(0f, Math.min(1f, frac));
        float lx = x + 10f;
        float bx = x + 100f, bw = panelW - 100f - 72f, bh = 10f;
        ui.text(label, lx, y + 2f, 13f, TEXT);
        ui.rect(bx, y + 4f, bw, bh, Ui.argb(130, 255, 255, 255));
        ui.rect(bx + 1f, y + 5f, bw - 2f, bh - 2f, Ui.argb(200, 12, 18, 26));
        float a = blink ? 0.55f + 0.45f * (float) Math.sin(time * 9f) : 1f;
        ui.rect(bx + 1f, y + 5f, (bw - 2f) * frac, bh - 2f, Ui.withAlpha(color, a));
        ui.textRight(value, x + panelW - 10f, y + 2f, 13f, blink ? Ui.withAlpha(color, a) : TEXT);
    }

    // ---------------------------------------------------------- status wspinaczki

    private void climbing(Ui ui, float x, float y, Player p, Vitals v, Weather w) {
        float pw = 340f, ph = 74f;
        panel(ui, x, y, pw, ph);
        ui.text("STATUS WSPINACZKI", x + 10f, y + 5f, 11f, DIM);

        Player.ClimbState st = p.getState();
        int col;
        switch (st) {
            case CLIMBING: case STEEP: col = WARN; break;
            case EXHAUSTED: case FALLING: case BLOCKED: col = BAD; break;
            case RESTING: col = ACCENT; break;
            default: col = GOOD;
        }
        ui.textShadow(st.label, x + 10f, y + 20f, 20f, col);

        // ikona zbocza o biezacym nachyleniu
        float ix = x + pw - 66f, iy = y + 54f;
        float deg = Math.min(80f, p.getSlopeDegrees());
        float len = 46f;
        float ex = ix + (float) Math.cos(Math.toRadians(deg)) * len;
        float ey = iy - (float) Math.sin(Math.toRadians(deg)) * len;
        ui.line(ix, iy, ix + len, iy, 1.5f, Ui.argb(140, 255, 255, 255));
        ui.line(ix, iy, ex, ey, 3f, col);
        ui.arc(ix, iy, 16f, 1.5f, 90f, 90f + deg, Ui.argb(200, 255, 255, 255));
        ui.textRight(Math.round(p.getSlopeDegrees()) + "°", x + pw - 10f, y + 6f, 14f, TEXT);

        // ryzyko
        int risk = 0;
        if (p.getSlopeTan() > 0.95f) risk++;
        if (p.getSlopeTan() > 1.8f) risk++;
        if (w.getWindSpeedMs() > 14f) risk++;
        if (v.getStamina() < 25f) risk++;
        if (v.getOxygen() < 45f) risk++;
        String rl = risk <= 1 ? "niskie" : (risk == 2 ? "średnie" : "wysokie");
        int rc = risk <= 1 ? GOOD : (risk == 2 ? WARN : BAD);
        ui.text("Ryzyko: ", x + 10f, y + 48f, 13f, DIM);
        ui.text(rl, x + 10f + ui.textWidth("Ryzyko: ", 13f), y + 48f, 13f, rc);
        for (int i = 0; i < 4; i++) {
            ui.rect(x + 130f + i * 14f, y + 51f, 10f, 8f, i < Math.min(4, risk + 1) ? rc : Ui.argb(80, 255, 255, 255));
        }
        ui.text("v " + String.format("%.1f", p.getSpeed()) + " m/s", x + 200f, y + 48f, 12f, DIM);
    }

    // ---------------------------------------------------------- zapasy, komunikaty, debug

    private void supplies(Ui ui, float rx, float y, Vitals v, Session s) {
        String t = "[Q] Woda " + v.getWaterSips() + "/" + Vitals.MAX_SIPS + "    [F] Jedzenie " + v.getFoodBars() + "/" + Vitals.MAX_FOOD
                + (s.isSheltered() ? "    OBÓZ BAZOWY" : "");
        float w = ui.textWidth(t, 13f) + 20f;
        panel(ui, rx - w, y - 6f, w, 28f);
        ui.text(t, rx - w + 10f, y, 13f, s.isSheltered() ? GOOD : TEXT);
    }

    private void toasts(Ui ui, float dt) {
        float baseY = ui.vh() - 16f - 74f - 34f;
        for (int i = toasts.size() - 1; i >= 0; i--) {
            float life = toastLife.get(i) - dt;
            if (life <= 0f) {
                toasts.remove(i);
                toastLife.remove(i);
                continue;
            }
            toastLife.set(i, life);
        }
        for (int i = 0; i < toasts.size(); i++) {
            float life = toastLife.get(i);
            float a = Math.min(1f, life / 0.8f);
            float y = baseY - (toasts.size() - 1 - i) * 24f;
            ui.textCentered(toasts.get(i), ui.vw() / 2f, y, 16f, Ui.withAlpha(TEXT, a));
        }
    }

    private void debug(Ui ui, Session s, float fps, int chunks) {
        float x = 16f, y = 236f;
        panel(ui, x, y, 260f, 92f);
        ui.text(String.format("FPS: %d   chunki: %d", Math.round(fps), chunks), x + 8f, y + 6f, 13f, TEXT);
        ui.text(String.format("XYZ: %.1f  %.1f  %.1f", s.player.getX(), s.player.getY(), s.player.getZ()), x + 8f, y + 26f, 13f, TEXT);
        ui.text("seed: " + s.seed, x + 8f, y + 46f, 13f, TEXT);
        ui.text(String.format("pogoda za %.0f s", s.weather.getTimeLeft()), x + 8f, y + 66f, 13f, DIM);
    }

    /** Ekran zemdlenia. */
    public void collapse(Ui ui, String reason, float alpha) {
        ui.textCentered("ZEMDLAŁEŚ", ui.vw() / 2f, ui.vh() / 2f - 40f, 46f, Ui.withAlpha(BAD, alpha));
        ui.textCentered(reason + ". Obudzisz się w obozie bazowym...", ui.vw() / 2f, ui.vh() / 2f + 16f, 18f, Ui.withAlpha(TEXT, alpha));
    }
}
