package game;

/**
 * Poslizgi na stromych, oblodzonych stokach (0.2.3).
 *
 * Dwa etapy:
 *  1. NARASTANIE RYZYKA: miernik poslizgu (0..1) rosnie, gdy nachylenie przekracza prog poslizgu
 *     danego podloza (lod ~24 stopnie, twardy snieg ~45). Rosnie szybciej podczas ruchu, w podmuchach,
 *     przy zmeczeniu i na podlozu o malej przyczepnosci; maleje, gdy gracz stoi pewnie, zabezpiecza sie
 *     (Ctrl) albo trzyma liny/chwyty. Impulsy (utrata rownowagi, urwany chwyt, ladowanie) dodaja do miernika.
 *  2. ZSUW: po przekroczeniu 1.0 gracz zsuwa sie po linii najwiekszego spadku z przyspieszeniem
 *     g * (sin - mu * cos), gdzie mu zalezy od podloza. Hamowanie (Ctrl = czekan/rece) dziala tym lepiej,
 *     im twardsze podloze i im wolniejszy zsuw; na lodzie prawie nie da sie wyhamowac.
 *
 * Klasa nie zna swiata ani gracza - dostaje kontekst {@link Ctx} i zwraca predkosc zsuwu, ktora Player
 * zamienia na ruch (z kolizjami).
 */
public final class SlipSystem {

    /** Efektywna grawitacja zsuwu [m/s^2] (mniejsza niz 26 skoku - tarcie sniegu i opor). */
    public static final float G = 18f;
    public static final float MAX_SPEED = 28f;
    public static final float MAX_SLIDE_TIME = 25f;

    /** Dane wejsciowe na klatke (wypelnia Player). */
    public static final class Ctx {
        public SurfaceType surface = SurfaceType.HARD_SNOW;
        public float slopeTan;          // nachylenie pod stopami
        public float gradX, gradZ;      // dh/dx, dh/dz
        public boolean onGround = true;
        public boolean moving;
        public float moveSpeed;
        public boolean brace;           // Ctrl: zabezpieczenie / hamowanie
        public boolean controlledDescent;
        public boolean roped;           // przy linie stalej
        public boolean hanging;         // wisimy na scianie (stok > prog marszu): decyduje jakosc podparcia, nie samo nachylenie
        public float support;           // 0..1 jakosc chwytow (0 gdy nie wspinamy sie)
        public float windK;             // 0..1 sila wiatru
        public float gust;              // 0..1 podmuch
        public float fatigue;           // 0..1
        public float arms;              // 0..100 wytrzymalosc rak
        public float steer;             // -1..1 (A/D) skret podczas zsuwu
        public float slopeMul = 1f;     // sprzet (raki): mnoznik progu poslizgu
        public float arrestMul = 1f;    // sprzet (czekan): mnoznik hamowania
        public boolean harness = true;  // uprzaz: pelna asekuracja liny
        public float uncontrolledDescent; // >0 gdy schodzimy stromo bez zabezpieczenia
    }

    private float meter;
    private float grace;
    private boolean sliding;
    private float dirX, dirZ, speed;
    private float slideTime;
    private boolean arresting;
    private boolean startedEvent, endedEvent;
    private boolean endedSafely;
    private float peakSpeed;

    // ------------------------------------------------------------ odczyt

    public boolean isSliding() { return sliding; }
    public float getMeter() { return meter; }
    public float getSpeed() { return sliding ? speed : 0f; }
    public float getDirX() { return dirX; }
    public float getDirZ() { return dirZ; }
    public float getVelX() { return sliding ? dirX * speed : 0f; }
    public float getVelZ() { return sliding ? dirZ * speed : 0f; }
    public boolean isArresting() { return sliding && arresting; }
    public float getSlideTime() { return slideTime; }

    /** Jednorazowo: poslizg wlasnie sie zaczal. */
    public boolean consumeStarted() { boolean b = startedEvent; startedEvent = false; return b; }

    /** Jednorazowo: poslizg wlasnie sie skonczyl (wynik: getLastPeakSpeed, wasSafeEnd). */
    public boolean consumeEnded() { boolean b = endedEvent; endedEvent = false; return b; }

    public boolean wasSafeEnd() { return endedSafely; }
    public float getLastPeakSpeed() { return peakSpeed; }

    public void reset() {
        meter = 0f;
        grace = 0f;
        sliding = false;
        speed = 0f;
        arresting = false;
        startedEvent = endedEvent = false;
    }

    // ------------------------------------------------------------ zdarzenia z zewnatrz

    /** Dodaje do miernika (utrata rownowagi, urwany chwyt...). Na plaskim miernik nie wywoluje zsuwu. */
    public void addPulse(float amount) {
        if (!sliding && grace <= 0f) meter = Math.min(1.2f, meter + amount);
    }

    /** Wymusza zsuw (np. ladowanie na stoku, puszczenie chwytu). Kierunek (dx, dz) - jednostkowy lub 0. */
    public void startSlide(float initialSpeed, float dx, float dz, float gradX, float gradZ) {
        float l = (float) Math.sqrt(dx * dx + dz * dz);
        if (l < 1e-4f) {
            float gl = (float) Math.sqrt(gradX * gradX + gradZ * gradZ);
            if (gl > 0.03f) { dx = -gradX; dz = -gradZ; l = gl; }
            else { dx = 1f; dz = 0f; l = 1f; }
        }
        dirX = dx / l;
        dirZ = dz / l;
        speed = Math.min(MAX_SPEED, Math.max(0.5f, initialSpeed));
        sliding = true;
        slideTime = 0f;
        peakSpeed = speed;
        meter = 1f;
        arresting = false;
        startedEvent = true;
    }

    /** Uderzenie w przeszkode (drzewo): zsuw wytraca predkosc. Zwraca sile uderzenia. */
    public float crash() {
        float impact = speed;
        speed *= 0.2f;
        return impact;
    }

    // ------------------------------------------------------------ symulacja

    public void update(float dt, Ctx c) {
        if (grace > 0f) grace -= dt;
        if (sliding) updateSlide(dt, c);
        else updateRisk(dt, c);
    }

    /** Prog poslizgu (tan) z uwzglednieniem sytuacji. */
    public static float effectiveSlipSlope(Ctx c) {
        float s = c.surface.slipSlope;
        if (c.brace) s *= 1.30f;                       // pozycja zabezpieczona: nizej, pewniej
        if (c.controlledDescent) s *= 1.60f;           // zejscie "tylem", z kontrola
        if (c.roped) s *= c.harness ? 5f : 3f;         // asekuracja liną (bez uprzezy slabsza)
        s *= c.slopeMul;
        s *= 1f - 0.20f * c.fatigue;
        s *= 1f - 0.18f * c.windK;
        return s;
    }

    private void updateRisk(float dt, Ctx c) {
        float pressure = 0f;
        if (c.onGround && grace <= 0f) {
            float gustK = 1f + c.gust * c.windK * 1.2f;
            if (c.hanging && !c.roped) {
                // wspinaczka: o poslizgu decyduje PODPARCIE (chwyty), a nie samo nachylenie.
                // Dobre chwyty (>= 0.6) trzymaja, slabe pozwalaja ześlizgnąć się; lod jest zdradliwy sam z siebie.
                float deficit = Math.max(0f, 0.6f - c.support);
                pressure = deficit * 0.5f * (1.35f - c.surface.traction) * gustK;
                if (c.surface == SurfaceType.ICE) pressure += 0.10f * Math.max(0f, c.slopeTan - 0.95f) * gustK * (1f - 0.7f * c.support);
                if (c.brace && !c.moving) pressure *= 0.4f;     // zaparty w miejscu
            } else if (!c.roped) {
                // marsz po stoku: liczy sie nachylenie wzgledem progu poslizgu podloza
                float excess = c.slopeTan - effectiveSlipSlope(c);
                if (excess > 0f) {
                    pressure = excess * 2.2f * (1.25f - c.surface.traction) * (c.moving ? 1f : 0.35f) * gustK;
                }
            }
            pressure += c.uncontrolledDescent * 1.4f;   // stromo w dol bez zabezpieczenia
        }
        if (pressure > 0f) {
            meter += pressure * dt;
        } else {
            float decay = (c.brace && !c.moving) ? 1.0f : 0.5f;
            meter = Math.max(0f, meter - decay * dt);
        }
        if (meter >= 1f && c.onGround) {
            startSlide(Math.max(1.2f, c.moveSpeed * 0.7f), 0f, 0f, c.gradX, c.gradZ);
        }
    }

    private void updateSlide(float dt, Ctx c) {
        slideTime += dt;
        float gl = (float) Math.sqrt(c.gradX * c.gradX + c.gradZ * c.gradZ);

        // kierunek skreca ku najwiekszemu spadkowi; A/D lekko koryguja tor
        if (gl > 0.03f) {
            float k = Math.min(1f, dt * (1.2f + 2.0f * gl));
            dirX += (-c.gradX / gl - dirX) * k;
            dirZ += (-c.gradZ / gl - dirZ) * k;
        }
        if (c.steer != 0f) {
            float ang = c.steer * 0.9f * dt * Math.min(1f, speed / 6f);
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            float nx = dirX * cs - dirZ * sn, nz = dirX * sn + dirZ * cs;
            dirX = nx;
            dirZ = nz;
        }
        float dl = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
        dirX /= dl;
        dirZ /= dl;

        // przyspieszenie: skladowa grawitacji - tarcie kinetyczne
        float inv = (float) (1.0 / Math.sqrt(1.0 + gl * gl));
        float sinT = gl * inv, cosT = inv;
        float a = G * (sinT - c.surface.slideFriction * cosT);
        // faza rozbiegu: w pierwszej ~1.2 s zsuw przyspiesza lagodniej - jest czas zareagowac (Ctrl)
        if (a > 0f) a *= 0.35f + 0.65f * Math.min(1f, slideTime / 1.2f);

        // hamowanie czekanem / rekoma
        arresting = false;
        if (c.brace && c.arms > 3f && c.onGround) {
            float armFactor = Math.max(0.2f, Math.min(1f, c.arms / 30f));
            float decel = c.surface.arrest * c.arrestMul * armFactor * 16f / (1f + speed * 0.10f);
            if (c.roped) decel += 12f;
            a -= decel;
            arresting = true;
        }
        speed += a * dt;
        speed -= speed * 0.015f * dt;
        speed = Math.max(0f, Math.min(MAX_SPEED, speed));
        peakSpeed = Math.max(peakSpeed, speed);

        boolean stalled = speed < 0.7f && (a <= 0.2f || arresting);
        if (stalled) endSlide(true);
        else if (slideTime > MAX_SLIDE_TIME) endSlide(false);   // zabezpieczenie: zsuw nie trwa w nieskonczonosc (np. dno szczeliny)
    }

    /** Konczy zsuw: safe=true gdy wyhamowano lub sam sie zatrzymal; false gdy przeszedl w lot. */
    public void endSlide(boolean safe) {
        if (!sliding) return;
        sliding = false;
        endedEvent = true;
        endedSafely = safe;
        meter = safe ? 0.15f : 0f;
        grace = 1.0f;
        arresting = false;
        if (safe) speed = 0f;
    }
}
