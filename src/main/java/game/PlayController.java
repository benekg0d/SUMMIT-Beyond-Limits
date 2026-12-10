package game;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Rozgrywka w trakcie wyprawy (0.3.4 - wydzielone z {@link Game}): klawisze, ruch gracza, parametry zyciowe,
 * pogoda, lawiny, utrata przytomnosci i powrot do obozu, efekty kamery, autozapis. Przejscia miedzy ekranami
 * (pauza, ekwipunek, mapa) i sam zapis wykonuje {@link Game} przez {@link Host}.
 */
final class PlayController {

    /** Rodzaj zadania zapisu - wykonywany przez Game po narysowaniu sceny (z miniatura). */
    enum SaveKind { MANUAL, AUTO, PAUSE_MENU, QUIT }

    interface Host {
        void pause();
        void openInventory(boolean depot);
        void openMap();
        void requestSave(SaveKind kind);
    }

    private final Settings settings;
    private final Input input;
    private final Camera camera;
    private final Hud hud;
    private final SoundManager sound;
    private final ParticleSystem particles;
    private final Host host;

    final CameraEffects fx = new CameraEffects();
    final PlayerModel playerModel = new PlayerModel();       // postac gracza w widoku FPS (0.3.3)
    private AvalancheSystem avalanches;                        // lawiny aktualnej sesji
    private float exposureTimer, buriedTimer, autosaveTimer;
    private float collapseT = -1f;
    private boolean collapseRespawned;
    private String collapseReason = "";
    private float fade, enterFade;

    PlayController(Settings settings, Input input, Camera camera, Hud hud, SoundManager sound, ParticleSystem particles, Host host) {
        this.settings = settings;
        this.input = input;
        this.camera = camera;
        this.hud = hud;
        this.sound = sound;
        this.particles = particles;
        this.host = host;
    }

    AvalancheSystem avalanches() { return avalanches; }
    float fade() { return fade; }
    boolean collapsing() { return collapseT >= 0f; }
    void resetAutosaveTimer() { autosaveTimer = 0f; }

    /** Ustawia stan po wejsciu do swiata. {@code fromLoading}: wejscie z czerni po ekranie ladowania. */
    void start(Session s, boolean isNew, boolean fromLoading) {
        avalanches = new AvalancheSystem(s.seed);
        buriedTimer = 0f;
        autosaveTimer = 0f;
        camera.setAngles(s.startYaw, s.startPitch);
        camera.setBaseFov(settings.fov);
        camera.setPosition(s.player.getX(), s.player.getEyeY(), s.player.getZ());
        playerModel.reset();
        playerModel.update(0f, s.player, camera, s.exp);
        fx.reset();
        hud.clearToasts();
        collapseT = -1f;
        fade = fromLoading ? 1f : 0f;
        enterFade = fromLoading ? 1f : 0f;
        if (sound != null) sound.setAmbientGain(1f);
        if (isNew) {
            hud.toast(Lang.f("toast.basecamp", Math.round(s.player.getAltitudeMeters())));
            hud.toast(Lang.t("toast.controls"));
        }
    }

    void update(float dt, Session s) {
        if (input.wasPressed(GLFW_KEY_ESCAPE)) {
            if (sound != null) sound.stopPlayerSounds();
            host.pause();
            return;
        }

        Player p = s.player;
        Vitals v = s.vitals;
        Weather w = s.weather;

        if (input.wasPressed(GLFW_KEY_F3)) {
            settings.showDebug = !settings.showDebug;
            settings.save();
        }
        if (settings.showDebug && input.wasPressed(GLFW_KEY_F8)) {          // tryb deweloperski: po 1 sztuce przedmiotow z modow
            int given = s.exp.giveModItems();
            hud.toast(Hud.Kind.INFO, "F8", Lang.f("toast.dev.give", given));
        }
        if (input.wasPressed(GLFW_KEY_F5)) {
            host.requestSave(SaveKind.MANUAL);
            autosaveTimer = 0f;
        }
        if (settings.autosaveMinutes > 0 && collapseT < 0f) {
            autosaveTimer += dt;
            if (autosaveTimer >= settings.autosaveMinutes * 60f) {
                autosaveTimer = 0f;
                host.requestSave(SaveKind.AUTO);
            }
        }

        if (enterFade > 0f && collapseT < 0f) {            // wejscie do gry z ekranu ladowania
            enterFade = Math.max(0f, enterFade - dt / 0.9f);
            fade = enterFade;
        }
        boolean collapsing = collapseT >= 0f;
        if (!collapsing) {
            handleExpeditionKeys(s, w);

            camera.rotate(input.consumeMouseX() * settings.mouseSensitivity, -input.consumeMouseY() * settings.mouseSensitivity);
            p.update(dt, input, camera, s.world, w, v);
            s.exp.update(dt, s, w);
            v.update(dt, p.getAltitudeMeters(), p.getActivity(), p.getSlopeTan(), w, s.isSheltered());
            String expMsg;
            while ((expMsg = s.exp.consumeMessage()) != null) hud.toast(expMsg);
            s.playTime += dt;
            s.recordTrail();

            if (p.consumeFatalFall()) startCollapse(Lang.t("collapse.fall"));
            else if (v.isCollapsed()) startCollapse(v.getCollapseReason());
        } else {
            input.consumeMouseX();
            input.consumeMouseY();
        }

        // lokalna ekspozycja na wiatr (oslonięte kotly vs odsloniete grzbiety)
        exposureTimer -= dt;
        if (exposureTimer <= 0f) {
            exposureTimer = 0.25f;
            w.setExposure(Wind.exposure(s.world, p.getX(), p.getZ(), p.getY(), w.windToX(), w.windToZ()));
        }
        w.update(dt, p.getAltitudeMeters());
        if (sound != null) {
            sound.updateAmbient(w);
            if (collapseT < 0f) sound.updatePlayer(dt, p, v);
            else sound.stopPlayerSounds();
        }
        s.world.update(p.getX(), p.getZ());
        camera.setPosition(p.getX(), p.getEyeY(), p.getZ());
        playerModel.update(dt, p, camera, s.exp);          // postac gracza (0.3.3)

        // lawiny (0.2.1): F6 wymusza lawine (test)
        if (input.wasPressed(GLFW_KEY_F6) && !avalanches.forceSpawn(s.world, p.getX(), p.getY(), p.getZ())) {
            hud.toast(Hud.Kind.WARN, Lang.t("toast.nosteep"));
        }
        avalanches.update(dt, s.world, w, particles, p.getX(), p.getY(), p.getZ(), collapseT < 0f && !s.isSheltered());
        String avMsg = avalanches.consumeMessage();
        if (avMsg != null) hud.toast(avMsg);
        int avEvent = avalanches.consumeEvent();
        if (avEvent != 0 && sound != null) sound.playAvalanche(avEvent == 2);
        String climbNote;
        while ((climbNote = p.consumeNotice()) != null) hud.toast(climbNote);
        float avHit = 0f;
        if (collapseT < 0f) {
            avHit = avalanches.hit(p.getX(), p.getY(), p.getZ());
            if (avHit > 0f) {
                v.spend(avHit * 45f * dt);
                p.shove(s.world, avalanches.getHitDirX() * avHit * 14f * dt, avalanches.getHitDirZ() * avHit * 14f * dt);
                buriedTimer += dt * avHit;
                if (buriedTimer > 1.1f) {
                    buriedTimer = 0f;
                    startCollapse(Lang.t("collapse.avalanche"));
                }
            } else {
                buriedTimer = Math.max(0f, buriedTimer - dt * 0.4f);
            }
        }
        fx.setAvalanche(Math.min(1f, avalanches.rumble(p.getX(), p.getZ()) * 0.7f + avHit));
        particles.update(dt, camera.getX(), camera.getY(), camera.getZ(), w, s.world);

        if (collapseT >= 0f) updateCollapse(dt, s);
        else fx.update(dt, camera, p, v, w, settings);
    }

    /** Klawisze wyprawy (0.3.1): ekwipunek, szybki dostep, namiot, liny, tlen, kuchenka. True = zmiana ekranu. */
    private boolean handleExpeditionKeys(Session s, Weather w) {
        Expedition ex = s.exp;
        if (input.wasPressed(GLFW_KEY_I) || input.wasPressed(GLFW_KEY_TAB)) { host.openInventory(false); return true; }
        if (input.wasPressed(GLFW_KEY_E)) {
            if (ex.activeDepot(s, null) != null) { host.openInventory(true); return true; }
            ex.pickupNearby(s);
        }
        if (input.wasPressed(GLFW_KEY_M)) { host.openMap(); return true; }
        if (input.wasPressed(GLFW_KEY_EQUAL) || input.wasPressed(GLFW_KEY_KP_ADD)) hud.zoomMap(1);
        if (input.wasPressed(GLFW_KEY_MINUS) || input.wasPressed(GLFW_KEY_KP_SUBTRACT)) hud.zoomMap(-1);
        if (input.wasPressed(GLFW_KEY_Q)) ex.drinkShortcut(s, w);
        if (input.wasPressed(GLFW_KEY_F)) ex.eatShortcut(s, w);
        for (int q = 0; q < Expedition.QUICK_SLOTS; q++) if (input.wasPressed(GLFW_KEY_1 + q)) ex.useQuick(q, s, w);
        if (input.wasPressed(GLFW_KEY_T)) ex.pitchOrPack(s);
        if (input.wasPressed(GLFW_KEY_G)) ex.placeAnchor(s);
        if (input.wasPressed(GLFW_KEY_H)) ex.removeAnchor(s);
        if (input.wasPressed(GLFW_KEY_O)) ex.toggleOxygen();
        if (input.wasPressed(GLFW_KEY_P)) ex.cycleOxygenFlow();
        if (input.wasPressed(GLFW_KEY_V)) {
            Stack stove = ex.pack.findFlag("stove");
            if (stove != null) ex.use(stove, s, w); else hud.toast(Lang.t("exp.nostove"));
        }
        return false;
    }

    private void startCollapse(String reason) {
        collapseT = 0f;
        collapseRespawned = false;
        collapseReason = reason;
    }

    private void updateCollapse(float dt, Session s) {
        collapseT += dt;
        // gracz osuwa sie na ziemie: kamera pochyla sie i przechyla
        float t = Math.min(collapseT, 2f);
        camera.setEffects(0f, t * 22f, -t * 28f, 0f, -t * 0.7f, 0f);

        if (collapseT < 2f) fade = collapseT / 2f;
        else if (collapseT < 3.8f) fade = 1f;
        else {
            if (!collapseRespawned) {
                collapseRespawned = true;
                s.player.teleport(s.world, s.lastCampX, s.lastCampZ);
                s.vitals.recoverAfterCollapse();
                camera.setAngles(s.startYaw, s.startPitch);
                camera.setPosition(s.player.getX(), s.player.getEyeY(), s.player.getZ());
                fx.reset();
                hud.toast(Lang.t("toast.wake"));
            }
            fade = Math.max(0f, 1f - (collapseT - 3.8f) / 1.5f);
            camera.clearEffects();
            if (collapseT >= 5.3f) {
                collapseT = -1f;
                fade = 0f;
            }
        }
    }

    /** Napis "utrata przytomnosci" nad scena (rysowany z HUD). */
    void drawCollapse(Ui ui) {
        if (collapseT >= 0f && collapseT > 0.8f && collapseT < 4.5f) {
            hud.collapse(ui, collapseReason, Math.min(1f, (collapseT - 0.8f) / 0.8f) * Math.min(1f, (4.5f - collapseT) / 0.6f));
        }
    }

    /** Czy klatka nadaje sie na miniature zapisu (nie w trakcie wygaszania do czerni). */
    boolean sceneVisible() { return fade < 0.35f; }
}
