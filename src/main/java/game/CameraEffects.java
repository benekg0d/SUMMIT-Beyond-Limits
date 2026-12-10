package game;

/**
 * Efekty kamery "totalnego symulatora": bujanie przy chodzie i biegu, oddech, wstrzas po ladowaniu,
 * drzenie od wiatru i zamieci, dreszcze z zimna, chwianie przy niedotlenieniu, zmiana FOV przy biegu.
 * Wylicza tez parametry post-processingu (winieta, szron, rozmycie, aberracja...).
 */
public class CameraEffects {

    // wynik dla post-processingu
    public float vignette, aberration, desat, frost, blur, grain, white, cold, pulse, fade;

    private float walkPhase;
    private float breathPhase;
    private float time;
    private float moveBlend;       // 0..1 plynne wejscie/wyjscie z ruchu
    private float sprintBlend;
    private float climbBlend;
    private float fovExtra;
    private float landDip, landVel;  // sprezyna ladowania
    private float shiver;
    private float kickR, kickRV, kickP, kickPV;   // sprezyny szarpniec (potkniecie, urwany chwyt)
    private float crouch;                          // 0..1 pochylenie przy zabezpieczeniu (Ctrl)
    private float avalanche;      // 0..1 - sila grzmotu/uderzenia lawiny (ustawiana z zewnatrz)

    /** Lawina w poblizu: drzenie kamery, bialy zamet i rozmycie. */
    public void setAvalanche(float level) { avalanche = clamp(level, 0f, 1f); }

    public void update(float dt, Camera cam, Player player, Vitals v, Weather w, Settings s) {
        float k = s.cameraEffects;
        float sk = s.screenEffects;
        time += dt;

        Player.ClimbState st = player.getState();
        boolean moving = player.getSpeed() > 0.3f && player.isOnGround();
        moveBlend = approach(moveBlend, moving ? 1f : 0f, dt * 6f);
        sprintBlend = approach(sprintBlend, st == Player.ClimbState.SPRINTING ? 1f : 0f, dt * 3f);
        climbBlend = approach(climbBlend, st == Player.ClimbState.CLIMBING ? 1f : 0f, dt * 3f);

        float speed = player.getSpeed();
        walkPhase += (float) (2 * Math.PI) * (speed / 3.2f) * dt;

        float fatigue = v.fatigue();
        float hypoxia = v.hypoxia();
        float coldK = v.cold();

        // oddech: szybszy i glebszy przy zmeczeniu, wysokosci i wysilku
        float breathRate = 1.1f + fatigue * 1.8f + hypoxia * 1.5f + sprintBlend * 1.2f + climbBlend * 0.8f;
        breathPhase += breathRate * dt * (float) Math.PI * 2f * 0.25f;
        float breathAmp = 0.010f + 0.020f * fatigue + 0.012f * hypoxia + 0.008f * sprintBlend;

        // ---- bujanie krokow
        float bobAmp = (0.035f + 0.045f * sprintBlend) * moveBlend;
        float bobY = (float) Math.cos(walkPhase * 2.0) * bobAmp * 0.8f;
        float bobX = (float) Math.sin(walkPhase) * bobAmp * 0.9f;
        float roll = (float) Math.sin(walkPhase) * (0.5f + 0.9f * sprintBlend + 1.2f * climbBlend) * moveBlend;
        float pitchBob = (float) Math.cos(walkPhase * 2.0) * (0.25f + 0.35f * sprintBlend) * moveBlend;

        // ---- oddech
        float breath = (float) Math.sin(breathPhase * 2.0);
        bobY += breath * breathAmp;
        pitchBob += breath * (0.15f + 0.5f * fatigue);

        // ---- ladowanie (sprezyna tlumiona)
        float impact = player.consumeLandingImpact();
        if (impact > 0f) landVel -= Math.min(impact, 30f) * 0.9f;
        float acc = -90f * landDip - 12f * landVel;
        landVel += acc * dt;
        landDip += landVel * dt;
        bobY += landDip * 0.04f;
        pitchBob += landDip * 0.6f;
        if (player.consumeJump()) landVel += 3f;

        // ---- wiatr i zamiec
        float wind = w.getWindSpeedMs();
        float windK = clamp((wind - 6f) / 24f, 0f, 1f) * (0.4f + 0.6f * w.getSnow());
        float shakeX = noise(time * 3.1f, 1f) * windK * 0.9f;
        float shakeY = noise(time * 2.7f, 7f) * windK * 0.7f;
        float shakeR = noise(time * 2.2f, 13f) * windK * 1.1f;

        // ---- postac na wietrze (0.2.1): pochylenie "w wiatr", glowa w dol pod wiatr, podmuchy
        float yawR = (float) Math.toRadians(cam.getYaw());
        float windRight = w.windToX() * (float) Math.cos(yawR) + w.windToZ() * (float) Math.sin(yawR);   // + = wieje w prawo ekranu
        float windAhead = w.windToX() * (float) Math.sin(yawR) - w.windToZ() * (float) Math.cos(yawR);   // + = wieje w plecy
        float lean = clamp((wind - 8f) / 22f, 0f, 1f) * (0.6f + 0.4f * w.getGust());
        float leanRoll = -windRight * lean * 2.0f;
        float leanPitch = -Math.max(0f, -windAhead) * lean * 2.5f;
        float leanShift = windRight * lean * 0.05f;

        // ---- lawina: grzmot i uderzenie
        shakeX += noise(time * 9.0f, 3f) * avalanche * 1.6f;
        shakeY += noise(time * 8.0f, 5f) * avalanche * 1.3f;
        shakeR += noise(time * 7.0f, 11f) * avalanche * 2.2f;

        // ---- wspinaczka (0.2.3): utrata rownowagi, poslizg, drzenie rak, kucanie
        ClimbFx cf = player.getClimbFx();
        kickRV += cf.kickRoll * 14f;                 // jednorazowe impulsy -> predkosc sprezyny
        kickPV += cf.kickPitch * 14f;
        cf.kickRoll = 0f;
        cf.kickPitch = 0f;
        kickRV += (-110f * kickR - 11f * kickRV) * dt;
        kickR += kickRV * dt;
        kickPV += (-110f * kickP - 11f * kickPV) * dt;
        kickP += kickPV * dt;

        float climbRoll = cf.swayRoll + kickR;
        float climbPitch = cf.swayPitch + kickP;
        float climbYaw = 0f;
        float slideFov = 0f;
        if (cf.slide01 > 0.01f) {
            float s01 = cf.slide01;
            slideFov = 10f * s01;                                                  // pedzace pole widzenia
            climbPitch += 5f * s01;                                                // zsuwajac sie, patrzymy "w gore"
            if (cf.slideOnIce) {                                                   // lod: gladko, bujanie i swist
                climbRoll += (float) Math.sin(time * 1.7f) * 3.0f * s01;
                climbYaw += noise(time * 5f, 21f) * 0.25f * s01;
            } else {                                                               // snieg: dudnienie, drgania
                climbRoll += noise(time * 12f, 17f) * 1.6f * s01;
                climbPitch += noise(time * 14f, 23f) * 1.1f * s01;
                climbYaw += noise(time * 11f, 31f) * 0.5f * s01;
            }
        }
        if (cf.tremor > 0.01f) {                                                   // zmeczone rece drza
            climbPitch += noise(time * 9f, 41f) * 0.45f * cf.tremor;
            climbYaw += noise(time * 8f, 43f) * 0.35f * cf.tremor;
            climbRoll += noise(time * 7f, 47f) * 0.5f * cf.tremor;
        }
        crouch = approach(crouch, player.isBracing() ? 1f : 0f, dt * 5f);          // kucanie obniza wzrok
        bobY -= 0.35f * crouch;

        // ---- dreszcze (zimno) ~ 14 Hz
        shiver = approach(shiver, coldK, dt * 0.5f);
        float sh = (float) Math.sin(time * 88.0) * shiver * 0.35f;
        float sh2 = (float) Math.sin(time * 71.0 + 1.3) * shiver * 0.25f;

        // ---- niedotlenienie: chwianie i falowanie pola widzenia
        float sway = (float) Math.sin(time * 0.9) * hypoxia * 2.2f + (float) Math.sin(time * 0.37 + 2.0) * hypoxia * 1.5f;
        float swayPitch = (float) Math.sin(time * 0.7 + 1.0) * hypoxia * 1.2f;

        // ---- opuszczona glowa przy wyczerpaniu
        float droop = v.isExhausted() ? -2.5f : -1.5f * fatigue;

        // ---- FOV
        float targetFov = 7f * sprintBlend + 2f * climbBlend + slideFov - 4f * hypoxia * 0.3f
                + (float) Math.sin(breathPhase * 2.0) * hypoxia * 1.2f;
        fovExtra = approach(fovExtra, targetFov, dt * 40f);

        cam.setEffects(
                fovExtra * k,
                (roll + shakeR + sway + leanRoll + climbRoll) * k + sh2 * 3f * k,
                (pitchBob + shakeY + swayPitch + droop + leanPitch + climbPitch) * k + sh * 2f * k,
                (shakeX + sh2 + climbYaw) * k,
                bobY * k,
                (bobX + leanShift) * k);

        // ---- post-processing
        float crit = v.getCritical();
        float pulseV = (0.5f + 0.5f * (float) Math.sin(breathPhase * 2.0)) * (fatigue * 0.6f + hypoxia * 0.4f);
        vignette = clamp(0.15f + hypoxia * 0.7f + fatigue * 0.25f + coldK * 0.25f + crit * 0.5f + cf.stun01 * 0.25f + cf.tremor * 0.15f + cf.slide01 * 0.1f, 0f, 1f) * sk;
        aberration = (hypoxia * 0.012f + crit * 0.01f + sprintBlend * 0.0015f + windK * 0.001f + avalanche * 0.008f) * sk;
        desat = clamp(hypoxia * 0.55f + coldK * 0.3f + crit * 0.4f, 0f, 0.85f) * sk;
        frost = clamp(coldK * 1.1f, 0f, 1f) * sk;
        blur = clamp(hypoxia * 0.55f + (v.isExhausted() ? 0.35f : 0f) + crit * 0.6f + avalanche * 0.35f + cf.stun01 * 0.3f + cf.slide01 * 0.15f, 0f, 1f) * sk;
        grain = (0.025f + 0.05f * w.getSnow() + 0.04f * hypoxia) * sk;
        float faceSnow = Math.max(0f, -windAhead) * lean * clamp(w.getSnow() + 0.3f, 0f, 1f) * 0.35f;   // snieg w twarz pod wiatr
        white = clamp(w.getSnow() * (w.getType() == Weather.Type.BLIZZARD ? 0.9f : 0.2f) + faceSnow + avalanche * 0.5f, 0f, 1f) * sk;
        cold = clamp(coldK + w.getSnow() * 0.3f, 0f, 1f) * sk;
        pulse = pulseV * sk;
    }

    public void reset() {
        vignette = aberration = desat = frost = blur = grain = white = cold = pulse = fade = 0f;
        landDip = landVel = 0f;
        kickR = kickRV = kickP = kickPV = 0f;
        crouch = 0f;
        moveBlend = sprintBlend = climbBlend = 0f;
        avalanche = 0f;
    }

    /** Gladki pseudo-szum 1D (suma sinusow) w [-1, 1]. */
    private static float noise(float t, float seed) {
        return (float) (Math.sin(t + seed) * 0.5 + Math.sin(t * 2.31 + seed * 1.7) * 0.3 + Math.sin(t * 5.17 + seed * 3.1) * 0.2);
    }

    private static float approach(float cur, float target, float step) {
        if (cur < target) return Math.min(target, cur + step);
        return Math.max(target, cur - step);
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
