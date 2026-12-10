package game;

import game.items.ItemType;

/**
 * Model postaci gracza (0.3.3): glowa, korpus (miednica + tulow), rece (ramie, przedramie, dlon), nogi (udo, podudzie)
 * i stopy, w stylu low poly - kazda czesc to prostopadloscian rozpiety miedzy stawami.
 * <p>
 * Klasa jest czysto CPU (bez OpenGL): {@link #update} liczy poze z ruchu gracza (marsz, bieg, wspinaczka,
 * zabezpieczenie, lot, poslizg), {@link #build} zapisuje trojkaty w ukladzie swiata do {@link MeshBuilder}.
 * Renderer wysyla je co klatke do dynamicznego bufora. Ani update, ani build nie alokuja pamieci.
 * <p>
 * Widok pozostaje FPS: kamera stoi w oczach gracza, a model jest rysowany bez glowy ({@code includeHead = false}),
 * odsuniety lekko do tylu, zeby kamera nigdy nie znalazla sie wewnatrz tulowia; patrzac w dol gracz widzi tulow,
 * rece, nogi i buty. Wymiary sa dobrane do {@link Player#EYE_HEIGHT} (oczy 1.65 m nad stopami).
 */
public final class PlayerModel {

    // ------------------------------------------------------------ wymiary [m]
    static final float THIGH = 0.45f, SHIN = 0.44f, ANKLE_H = 0.09f;
    static final float HIP_HALF = 0.10f, SHOULDER_HALF = 0.20f;
    static final float PELVIS_UP = 0.08f, TORSO_LEN = 0.42f;
    static final float UPPER_ARM = 0.29f, FOREARM = 0.27f, HAND = 0.09f;
    static final float NECK_LEN = 0.12f, HEAD_HALF = 0.11f;
    /** Odsuniecie ciala za oczy (widok FPS); patrzac w dol rosnie, zeby tulow nie wchodzil w kamere. */
    static final float BODY_BACK = 0.10f, BODY_BACK_LOOK_DOWN = 0.06f;

    // ------------------------------------------------------------ indeksy stawow (uklad lokalny: s = w prawo, u = w gore, w = do przodu)
    static final int PELVIS = 0, CHEST = 1, NECK = 2, HEAD = 3,
            HIP_L = 4, KNEE_L = 5, ANKLE_L = 6, HIP_R = 7, KNEE_R = 8, ANKLE_R = 9,
            SHOULDER_L = 10, ELBOW_L = 11, WRIST_L = 12, SHOULDER_R = 13, ELBOW_R = 14, WRIST_R = 15;
    static final int JOINTS = 16;

    /** Pozycje stawow w ukladzie lokalnym ciala (s, u, w) - liczone w update(). */
    private final float[] joint = new float[JOINTS * 3];

    // ------------------------------------------------------------ stan
    private float px, py, pz, yawDeg, pitchDeg;
    private float walkPhase, climbPhase, breath;
    private float moveBlend, sprintBlend, climbBlend, crouchBlend, airBlend, slideBlend, steepBlend;
    private boolean posed;

    // ------------------------------------------------------------ stroj (kolory 0..1)
    private final float[] jacket = rgb(0xFF3A5A78), pants = rgb(0xFF2E3440), gloves = rgb(0xFFD9A982),
            boots = rgb(0xFF5A4636), helmet = rgb(0xFFE8E2D0), pack = rgb(0xFF4A5A3A), skin = rgb(0xFFD9A982),
            crampon = rgb(0xFF8A9098);
    private boolean hasHelmet, hasPack, hasCrampons;

    // ------------------------------------------------------------ poza (katy w radianach)
    private float thighL, thighR, kneeL, kneeR, armL, armR, elbowL, elbowR, armSpread, lean;

    public PlayerModel() {
        pose();
    }

    /** Wyrownuje animacje (nowa sesja / teleport) - bez "dojezdzania" z poprzedniej pozy. */
    public void reset() {
        walkPhase = climbPhase = breath = 0f;
        moveBlend = sprintBlend = climbBlend = crouchBlend = airBlend = slideBlend = steepBlend = 0f;
        posed = false;
    }

    // ------------------------------------------------------------ aktualizacja

    /** Aktualizacja z gry: polozenie i stan gracza, kierunek kamery, noszone wyposazenie. */
    public void update(float dt, Player p, Camera cam, Expedition exp) {
        if (exp != null) setOutfit(exp);
        update(dt, p.getX(), p.getY(), p.getZ(), cam.getYaw(), cam.getPitch(),
                p.getState(), p.getSpeed(), p.isOnGround(), p.isBracing());
    }

    /**
     * Aktualizacja z prymitywow (testy, podglady). {@code y} = stopy gracza, {@code yaw}/{@code pitch} w stopniach
     * jak w {@link Camera} (yaw 0 = -Z, rosnie ku +X).
     */
    public void update(float dt, float x, float y, float z, float yaw, float pitch,
                       Player.ClimbState st, float speed, boolean onGround, boolean bracing) {
        px = x; py = y; pz = z; yawDeg = yaw; pitchDeg = pitch;
        if (!posed) dt = 10f;                               // pierwsza klatka: od razu poza docelowa (bez fazy ruchu)
        float k = Math.min(1f, dt * 8f);
        boolean moving = speed > 0.3f && onGround;
        moveBlend = approach(moveBlend, moving ? 1f : 0f, dt * 6f);
        sprintBlend = approach(sprintBlend, st == Player.ClimbState.SPRINTING ? 1f : 0f, dt * 4f);
        boolean climbing = st == Player.ClimbState.CLIMBING || st == Player.ClimbState.BLOCKED;
        climbBlend = approach(climbBlend, climbing ? 1f : 0f, dt * 4f);
        steepBlend = approach(steepBlend, st == Player.ClimbState.STEEP || st == Player.ClimbState.DESCENDING ? 1f : 0f, dt * 3f);
        crouchBlend = approach(crouchBlend, bracing ? 1f : 0f, dt * 6f);
        boolean air = !onGround && (st == Player.ClimbState.AIR || st == Player.ClimbState.FALLING);
        airBlend = approach(airBlend, air ? 1f : 0f, dt * 5f);
        slideBlend = approach(slideBlend, st == Player.ClimbState.SLIDING || st == Player.ClimbState.STUMBLING ? 1f : 0f, dt * 5f);

        if (posed) {
            float v = Math.min(speed, 12f);
            walkPhase = wrap(walkPhase + (float) (2 * Math.PI) * (v / 3.2f) * dt);   // ten sam rytm co bujanie kamery
            climbPhase = wrap(climbPhase + dt * (1.6f + 2.4f * Math.min(1f, v)) * climbBlend);
            breath = wrap(breath + dt * 1.6f);
        }
        posed = true;
        poseAngles(k);
        pose();
    }

    /** Kolory i elementy stroju z noszonego wyposazenia (kurtka, rekawice, buty, kask, plecak, raki). */
    public void setOutfit(Expedition exp) {
        colorOf(exp.wornIn(ItemType.Slot.JACKET), jacket, 0xFF3A5A78);
        Stack g = exp.wornIn(ItemType.Slot.GLOVES);
        if (g != null) copyRgb(g.type.color, gloves); else System.arraycopy(skin, 0, gloves, 0, 3);
        colorOf(exp.wornIn(ItemType.Slot.BOOTS), boots, 0xFF5A4636);
        Stack h = exp.wornIn(ItemType.Slot.HELMET);
        hasHelmet = h != null;
        if (h != null) copyRgb(h.type.color, helmet);
        Stack b = exp.wornIn(ItemType.Slot.BACKPACK);
        hasPack = b != null;
        if (b != null) copyRgb(b.type.color, pack);
        hasCrampons = exp.wornIn(ItemType.Slot.CRAMPONS) != null;
    }

    private void poseAngles(float k) {
        float s = (float) Math.sin(walkPhase), c = (float) Math.cos(walkPhase);
        float m = moveBlend;
        float swing = s * (0.42f + 0.22f * sprintBlend) * m;
        float idle = (float) Math.sin(breath) * 0.02f;

        // marsz / bieg
        float tL = swing, tR = -swing;
        float kL = 0.06f + m * (0.65f + 0.3f * sprintBlend) * Math.max(0f, c);
        float kR = 0.06f + m * (0.65f + 0.3f * sprintBlend) * Math.max(0f, -c);
        float aL = -swing * 0.85f + idle, aR = swing * 0.85f + idle;
        float eL = 0.18f + 0.25f * m + 0.5f * sprintBlend, eR = eL;
        float spread = 0.10f;
        float ln = 0.04f + 0.10f * sprintBlend + 0.14f * steepBlend;

        // wspinaczka: naprzemienne siegniecia rekami w gore i wysokie kroki
        if (climbBlend > 0.001f) {
            float cs = (float) Math.sin(climbPhase);
            float cb = climbBlend;
            tL = mix(tL, 0.75f + 0.40f * cs, cb);
            tR = mix(tR, 0.75f - 0.40f * cs, cb);
            kL = mix(kL, 1.25f + 0.35f * cs, cb);
            kR = mix(kR, 1.25f - 0.35f * cs, cb);
            aL = mix(aL, 2.55f + 0.35f * cs, cb);
            aR = mix(aR, 2.55f - 0.35f * cs, cb);
            eL = mix(eL, 0.45f - 0.25f * cs, cb);
            eR = mix(eR, 0.45f + 0.25f * cs, cb);
            spread = mix(spread, 0.22f, cb);
            ln = mix(ln, 0.28f, cb);
        }
        // zabezpieczenie (Ctrl): przysiad, rece przed soba
        if (crouchBlend > 0.001f) {
            float cb = crouchBlend;
            tL = mix(tL, 1.00f, cb); tR = mix(tR, 0.90f, cb);
            kL = mix(kL, 1.75f, cb); kR = mix(kR, 1.65f, cb);
            aL = mix(aL, 0.70f, cb); aR = mix(aR, 0.80f, cb);
            eL = mix(eL, 0.95f, cb); eR = mix(eR, 0.95f, cb);
            ln = mix(ln, 0.45f, cb);
        }
        // lot: nogi podkulone, rece na boki
        if (airBlend > 0.001f) {
            float ab = airBlend;
            tL = mix(tL, 0.45f, ab); tR = mix(tR, 0.20f, ab);
            kL = mix(kL, 0.95f, ab); kR = mix(kR, 0.70f, ab);
            aL = mix(aL, 0.55f, ab); aR = mix(aR, 0.55f, ab);
            spread = mix(spread, 0.55f, ab);
        }
        // poslizg / utrata rownowagi: odchylenie do tylu, rece rozlozone
        if (slideBlend > 0.001f) {
            float sb = slideBlend;
            tL = mix(tL, 0.65f, sb); tR = mix(tR, 0.45f, sb);
            kL = mix(kL, 0.55f, sb); kR = mix(kR, 0.35f, sb);
            aL = mix(aL, 0.90f, sb); aR = mix(aR, 0.70f, sb);
            spread = mix(spread, 0.75f, sb);
            ln = mix(ln, -0.22f, sb);
        }

        // wygladzenie (brak skokow pozy przy zmianie stanu)
        thighL += (tL - thighL) * k; thighR += (tR - thighR) * k;
        kneeL += (kL - kneeL) * k; kneeR += (kR - kneeR) * k;
        armL += (aL - armL) * k; armR += (aR - armR) * k;
        elbowL += (eL - elbowL) * k; elbowR += (eR - elbowR) * k;
        armSpread += (spread - armSpread) * k;
        lean += (ln - lean) * k;
    }

    /** Stawy w ukladzie lokalnym z katow pozy. Nizsza stopa zawsze stoi na wysokosci ANKLE_H (na podlozu). */
    private void pose() {
        float vL = THIGH * cos(thighL) + SHIN * cos(thighL - kneeL);
        float vR = THIGH * cos(thighR) + SHIN * cos(thighR - kneeR);
        float hipY = ANKLE_H + Math.max(vL, vR);

        leg(HIP_L, KNEE_L, ANKLE_L, -HIP_HALF, hipY, thighL, kneeL);
        leg(HIP_R, KNEE_R, ANKLE_R, HIP_HALF, hipY, thighR, kneeR);

        set(PELVIS, 0f, hipY + PELVIS_UP, 0f);
        float sl = sin(lean), cl = cos(lean);
        set(CHEST, 0f, hipY + PELVIS_UP + cl * TORSO_LEN, sl * TORSO_LEN);
        float nu = joint[CHEST * 3 + 1], nw = joint[CHEST * 3 + 2];
        set(NECK, 0f, nu + cl * NECK_LEN, nw + sl * NECK_LEN);
        set(HEAD, 0f, nu + cl * (NECK_LEN + HEAD_HALF), nw + sl * (NECK_LEN + HEAD_HALF) + 0.02f);

        float shU = nu - cl * 0.05f, shW = nw - sl * 0.05f;
        arm(SHOULDER_L, ELBOW_L, WRIST_L, -1f, shU, shW, armL, elbowL);
        arm(SHOULDER_R, ELBOW_R, WRIST_R, 1f, shU, shW, armR, elbowR);
    }

    private void leg(int hip, int knee, int ankle, float side, float hipY, float thigh, float kneeBend) {
        set(hip, side, hipY, 0f);
        float ku = hipY - cos(thigh) * THIGH, kw = sin(thigh) * THIGH;
        set(knee, side, ku, kw);
        float shin = thigh - kneeBend;
        set(ankle, side, ku - cos(shin) * SHIN, kw + sin(shin) * SHIN);
    }

    private void arm(int sh, int el, int wr, float side, float shU, float shW, float shoulder, float elbow) {
        float ss = side * SHOULDER_HALF;
        set(sh, ss, shU, shW);
        float sp = sin(armSpread), cp = cos(armSpread);
        float eu = shU - cos(shoulder) * cp * UPPER_ARM, ew = shW + sin(shoulder) * cp * UPPER_ARM, es = ss + side * sp * UPPER_ARM;
        set(el, es, eu, ew);
        float fa = shoulder + elbow;
        set(wr, es + side * sp * 0.4f * FOREARM, eu - cos(fa) * cp * FOREARM, ew + sin(fa) * cp * FOREARM);
    }

    // ------------------------------------------------------------ geometria

    /**
     * Dopisuje trojkaty modelu (uklad swiata) do {@code mb}. {@code includeHead = false} w widoku FPS
     * (kamera jest w glowie). Zwraca liczbe dopisanych wierzcholkow.
     */
    public int build(MeshBuilder mb, boolean includeHead) {
        int before = mb.vertexCount();
        target = mb;
        // baza ciala: przod = kierunek patrzenia (poziomo), prawo = jak w Camera
        float yr = (float) Math.toRadians(yawDeg);
        fx = (float) Math.sin(yr); fz = -(float) Math.cos(yr);
        rx = -fz; rz = fx;
        float back = BODY_BACK + BODY_BACK_LOOK_DOWN * Math.max(0f, -pitchDeg) / 89f;
        ox = px - fx * back; oy = py; oz = pz - fz * back;

        // nogi i stopy
        limb(HIP_L, KNEE_L, 0.085f, 0.09f, pants);
        limb(KNEE_L, ANKLE_L, 0.07f, 0.075f, pants);
        foot(ANKLE_L);
        limb(HIP_R, KNEE_R, 0.085f, 0.09f, pants);
        limb(KNEE_R, ANKLE_R, 0.07f, 0.075f, pants);
        foot(ANKLE_R);

        // korpus: miednica + tulow (+ plecak)
        float sl = sin(lean), cl = cos(lean);
        float pu = joint[PELVIS * 3 + 1];
        part(mb, 0f, pu - 0.02f, 0f, cl, sl, 0.18f, 0.11f, 0.10f, pants);
        float tu = pu + cl * TORSO_LEN * 0.5f, tw = sl * TORSO_LEN * 0.5f;
        part(mb, 0f, tu, tw, cl, sl, 0.20f, 0.125f, TORSO_LEN * 0.5f, jacket);
        if (hasPack) part(mb, 0f, tu + sl * 0.24f + cl * 0.02f, tw - cl * 0.24f + sl * 0.02f, cl, sl, 0.16f, 0.11f, 0.27f, pack);  // za plecami

        // rece
        limb(SHOULDER_L, ELBOW_L, 0.065f, 0.07f, jacket);
        limb(ELBOW_L, WRIST_L, 0.055f, 0.06f, jacket);
        hand(ELBOW_L, WRIST_L);
        limb(SHOULDER_R, ELBOW_R, 0.065f, 0.07f, jacket);
        limb(ELBOW_R, WRIST_R, 0.055f, 0.06f, jacket);
        hand(ELBOW_R, WRIST_R);

        if (includeHead) {
            limb(CHEST, NECK, 0.05f, 0.05f, skin);
            float hu = joint[HEAD * 3 + 1], hw = joint[HEAD * 3 + 2];
            part(mb, 0f, hu, hw, cl, sl, HEAD_HALF * 0.9f, HEAD_HALF, HEAD_HALF, skin);
            if (hasHelmet) part(mb, 0f, hu + cl * 0.07f, hw + sl * 0.07f, cl, sl, HEAD_HALF + 0.02f, HEAD_HALF + 0.025f, 0.06f, helmet);
        }
        target = null;
        return mb.vertexCount() - before;
    }

    // baza biezacego build() (pola, zeby nie przekazywac kilkunastu argumentow i nie alokowac)
    private float fx, fz, rx, rz, ox, oy, oz;
    private MeshBuilder target;

    private float wx(float s, float w) { return ox + rx * s + fx * w; }
    private float wz(float s, float w) { return oz + rz * s + fz * w; }

    /** Prostopadloscian miedzy dwoma stawami; szerokosc wzdluz osi "w prawo" ciala. */
    private void limb(int a, int b, float halfWidth, float halfDepth, float[] col) {
        float as = joint[a * 3], au = joint[a * 3 + 1], aw = joint[a * 3 + 2];
        float bs = joint[b * 3], bu = joint[b * 3 + 1], bw = joint[b * 3 + 2];
        float ax = wx(as, aw), ay = oy + au, az = wz(as, aw);
        float bx = wx(bs, bw), by = oy + bu, bz = wz(bs, bw);
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return;
        dx /= len; dy /= len; dz /= len;
        // os boczna: "prawo" ciala rzutowane prostopadle do kosci
        float d = rx * dx + rz * dz;
        float sx = rx - dx * d, sy = -dy * d, sz = rz - dz * d;
        float sLen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sLen < 1e-4f) { sx = fx; sy = 0f; sz = fz; sLen = 1f; }
        sx /= sLen; sy /= sLen; sz /= sLen;
        // trzecia os = kosc x bok
        float qx = dy * sz - dz * sy, qy = dz * sx - dx * sz, qz = dx * sy - dy * sx;
        target.orientedBox((ax + bx) * 0.5f, (ay + by) * 0.5f, (az + bz) * 0.5f,
                dx, dy, dz, len * 0.5f + 0.025f, sx, sy, sz, halfWidth, qx, qy, qz, halfDepth,
                col[0], col[1], col[2]);
    }

    /** Czesc tulowia/glowy: os pionowa pochylona o "lean" do przodu (cl = cos, sl = sin). */
    private void part(MeshBuilder mb, float s, float u, float w, float cl, float sl,
                      float halfSide, float halfDepth, float halfUp, float[] col) {
        // up' = (0, cl, sl) lokalnie, fwd' = (0, -sl, cl)
        float upx = fx * sl, upy = cl, upz = fz * sl;
        float fwx = fx * cl, fwy = -sl, fwz = fz * cl;
        mb.orientedBox(wx(s, w), oy + u, wz(s, w), rx, 0f, rz, halfSide, upx, upy, upz, halfUp, fwx, fwy, fwz, halfDepth,
                col[0], col[1], col[2]);
    }

    /** But (i raki): od piety do palcow, poziomo w kierunku patrzenia. */
    private void foot(int ankle) {
        float s = joint[ankle * 3], u = joint[ankle * 3 + 1], w = joint[ankle * 3 + 2];
        float cu = u - ANKLE_H * 0.5f, cw = w + 0.07f;
        target.orientedBox(wx(s, cw), oy + cu, wz(s, cw), fx, 0f, fz, 0.15f, rx, 0f, rz, 0.065f, 0f, 1f, 0f, ANKLE_H * 0.5f + 0.01f,
                boots[0], boots[1], boots[2]);
        if (hasCrampons)
            target.orientedBox(wx(s, cw), oy + cu - ANKLE_H * 0.5f - 0.005f, wz(s, cw), fx, 0f, fz, 0.14f, rx, 0f, rz, 0.055f, 0f, 1f, 0f, 0.012f,
                    crampon[0], crampon[1], crampon[2]);
    }

    /** Dlon: krotki klocek przedluzajacy przedramie za nadgarstkiem. */
    private void hand(int elbow, int wrist) {
        float es = joint[elbow * 3], eu = joint[elbow * 3 + 1], ew = joint[elbow * 3 + 2];
        float ws = joint[wrist * 3], wu = joint[wrist * 3 + 1], ww = joint[wrist * 3 + 2];
        float ds = ws - es, du = wu - eu, dw = ww - ew;
        float l = (float) Math.sqrt(ds * ds + du * du + dw * dw);
        if (l < 1e-4f) return;
        float k = HAND / l;
        float hs = ws + ds * k, hu = wu + du * k, hw = ww + dw * k;
        float ax = wx(ws, ww), ay = oy + wu, az = wz(ws, ww);
        float bx = wx(hs, hw), by = oy + hu, bz = wz(hs, hw);
        float dx = (bx - ax) / HAND, dy = (by - ay) / HAND, dz = (bz - az) / HAND;
        float d = rx * dx + rz * dz;
        float sx = rx - dx * d, sy = -dy * d, sz = rz - dz * d;
        float sLen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sLen < 1e-4f) { sx = fx; sy = 0f; sz = fz; sLen = 1f; }
        sx /= sLen; sy /= sLen; sz /= sLen;
        float qx = dy * sz - dz * sy, qy = dz * sx - dx * sz, qz = dx * sy - dy * sx;
        target.orientedBox((ax + bx) * 0.5f, (ay + by) * 0.5f, (az + bz) * 0.5f,
                dx, dy, dz, HAND * 0.5f + 0.01f, sx, sy, sz, 0.05f, qx, qy, qz, 0.035f, gloves[0], gloves[1], gloves[2]);
    }

    // ------------------------------------------------------------ dostep (testy, debug)

    /** Polozenie stawu w ukladzie swiata (po ostatnim build/update). out[0..2] = x, y, z. */
    public void jointWorld(int index, float[] out) {
        float yr = (float) Math.toRadians(yawDeg);
        float f1 = (float) Math.sin(yr), f2 = -(float) Math.cos(yr);
        float back = BODY_BACK + BODY_BACK_LOOK_DOWN * Math.max(0f, -pitchDeg) / 89f;
        float s = joint[index * 3], u = joint[index * 3 + 1], w = joint[index * 3 + 2];
        out[0] = px - f1 * back + (-f2) * s + f1 * w;
        out[1] = py + u;
        out[2] = pz - f2 * back + f1 * s + f2 * w;
    }

    public boolean hasHelmet() { return hasHelmet; }
    public boolean hasPack() { return hasPack; }

    // ------------------------------------------------------------ pomocnicze

    private void set(int i, float s, float u, float w) {
        joint[i * 3] = s;
        joint[i * 3 + 1] = u;
        joint[i * 3 + 2] = w;
    }

    private static float sin(float a) { return (float) Math.sin(a); }
    private static float cos(float a) { return (float) Math.cos(a); }
    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    private static float approach(float v, float target, float step) {
        if (v < target) return Math.min(target, v + step);
        return Math.max(target, v - step);
    }

    private static float wrap(float a) {
        float tp = (float) (2 * Math.PI);
        return a >= tp ? a - tp * (float) Math.floor(a / tp) : a;
    }

    private static float[] rgb(int argb) {
        float[] c = new float[3];
        copyRgb(argb, c);
        return c;
    }

    private static void copyRgb(int argb, float[] out) {
        out[0] = ((argb >> 16) & 0xFF) / 255f;
        out[1] = ((argb >> 8) & 0xFF) / 255f;
        out[2] = (argb & 0xFF) / 255f;
    }

    private static void colorOf(Stack st, float[] out, int fallback) {
        copyRgb(st != null && st.type != null ? st.type.color : fallback, out);
    }
}
