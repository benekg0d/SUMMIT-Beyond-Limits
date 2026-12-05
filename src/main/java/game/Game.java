package game;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;

import java.util.Random;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/** Okno, petla gry, maszyna stanow (menu / gra / pauza) i spinanie modulow. */
public class Game {

    private static final String TITLE = "SUMMIT: Beyond Limits 0.2.1";
    private static final long MENU_SEED = 8848L;

    private enum State { MENU, PLAYING, PAUSED }

    private final Long initialSeed;          // seed z linii polecen (tylko dla pierwszej nowej gry)
    private boolean initialSeedUsed;

    private long window;
    private int width = 1280, height = 720;         // piksele framebuffera
    private int winW = 1280, winH = 720;            // rozmiar okna (do myszy)
    private int savedX = 100, savedY = 100, savedW = 1280, savedH = 720;
    private boolean isFullscreen;

    private final Settings settings = new Settings();
    private Input input;
    private Camera camera;
    private Renderer renderer;
    private Ui ui;
    private Hud hud;
    private Menu menu;
    // Modul audio jest dodatkiem; logika rozgrywki pozostaje bez zmian.
    private SoundManager soundManager;
    private ParticleSystem particles;       // snieg, wiatr, wiatr sniezny, czastki lawin (0.2.1)
    private AvalancheSystem avalanches;     // lawiny aktualnej sesji
    private float exposureTimer;
    private float buriedTimer;
    private final CameraEffects fx = new CameraEffects();
    private final CameraEffects menuFx = new CameraEffects();
    private final Atmosphere atm = new Atmosphere();

    private State state = State.MENU;
    private Session session;
    private World menuWorld;
    private Weather menuWeather;
    private float menuX, menuZ, menuBaseY, menuPeakX, menuPeakZ;

    private float time;
    private float fps = 60f;
    private float collapseT = -1f;
    private boolean collapseRespawned;
    private String collapseReason = "";
    private float fade;

    public Game(Long seed) {
        this.initialSeed = seed;
    }

    public void run() {
        init();
        loop();
        cleanup();
    }

    // ============================================================ inicjalizacja

    private void init() {
        settings.load();
        GLFWErrorCallback.createPrint(System.err).set();

        if (!glfwInit()) {
            throw new IllegalStateException("Nie mozna uruchomic GLFW!");
        }

        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE); // wymagane na macOS, nieszkodliwe gdzie indziej

        window = glfwCreateWindow(width, height, TITLE, 0, 0);
        if (window == 0) {
            throw new RuntimeException("Nie mozna utworzyc okna!");
        }

        glfwMakeContextCurrent(window);
        glfwSwapInterval(settings.vsync ? 1 : 0);
        GL.createCapabilities();

        int[] fbw = new int[1], fbh = new int[1], ww = new int[1], wh = new int[1];
        glfwGetFramebufferSize(window, fbw, fbh);
        glfwGetWindowSize(window, ww, wh);
        width = fbw[0];
        height = fbh[0];
        winW = Math.max(1, ww[0]);
        winH = Math.max(1, wh[0]);
        savedW = winW;
        savedH = winH;

        input = new Input(window);
        camera = new Camera();
        camera.setAspect(width, height);
        camera.setBaseFov(settings.fov);

        renderer = new Renderer();
        renderer.init(width, height);
        particles = new ParticleSystem();
        particles.init();
        ui = new Ui();
        ui.init();
        hud = new Hud();
        menu = new Menu(settings);

        glfwSetFramebufferSizeCallback(window, (w, fbWidth, fbHeight) -> {
            width = fbWidth;
            height = fbHeight;
            if (fbHeight > 0 && fbWidth > 0) {
                renderer.resize(fbWidth, fbHeight);
                camera.setAspect(fbWidth, fbHeight);
            }
        });
        glfwSetWindowSizeCallback(window, (w, nw, nh) -> {
            if (nw > 0 && nh > 0) {
                winW = nw;
                winH = nh;
            }
        });

        // swiat w tle menu: powolny przelot nad masywem
        menuWorld = new World(MENU_SEED);
        menuWorld.setLoadRadius(settings.viewDistance);
        menuWeather = new Weather(MENU_SEED);
        soundManager = new SoundManager();
        soundManager.updateAmbient(menuWeather);
        WorldGenerator gen = menuWorld.getGenerator();
        float[] spawn = gen.findSpawn();
        float[] peak = gen.findHighest(spawn[0], spawn[1], 700f);
        menuX = spawn[0];
        menuZ = spawn[1];
        menuPeakX = peak[0];
        menuPeakZ = peak[1];
        menuBaseY = gen.groundHeight(menuX, menuZ);
        menuWorld.preload(menuX, menuZ, 4);
        menuFx.vignette = 0.35f;
        menuFx.grain = 0.03f;

        if (settings.fullscreen) applyFullscreen(true);

        System.out.println("SUMMIT: Beyond Limits - uruchomiono.");
        enterMenu(false);
    }

    // ============================================================ petla

    private void loop() {
        double lastTime = glfwGetTime();

        while (!glfwWindowShouldClose(window)) {
            glfwPollEvents();

            double now = glfwGetTime();
            float dt = (float) Math.min(now - lastTime, 0.1);
            lastTime = now;
            if (dt > 0f) fps += (1f / dt - fps) * 0.1f;
            time += dt;

            if (width <= 0 || height <= 0) {       // okno zminimalizowane
                input.endFrame();
                continue;
            }

            if (state == State.MENU) updateMenuState(dt);
            else if (state == State.PLAYING) updatePlaying(dt);
            else updatePaused(dt);

            if (state == State.MENU) renderMenu();
            else renderGame(dt);

            glfwSwapBuffers(window);
            input.endFrame();
        }
    }

    // ============================================================ menu glowne

    private void enterMenu(boolean hasSession) {
        state = State.MENU;
        if (soundManager != null) {
            soundManager.stopPlayerSounds();
            soundManager.updateAmbient(menuWeather);
        }
        input.setCaptured(false);
        renderer.clearMeshes();
        particles.reset();
        menu.show(Menu.Screen.MAIN, hasSession);
    }

    private float[] menuCursor() {
        float scale = height / 720f * settings.uiScale;
        float mx = input.getCursorX() * ((float) width / winW) / scale;
        float my = input.getCursorY() * ((float) height / winH) / scale;
        return new float[]{mx, my};
    }

    private void updateMenuState(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = menuCursor();
        menu.update(dt, input, m[0], m[1]);
        handleMenuAction(menu.consumeAction());
        if (menu.consumeSettingsChanged()) applySettings();

        // kamera przelotowa
        float t = time;
        float ang = t * 0.035f;
        float cx = menuX + (float) Math.cos(ang) * 40f;
        float cz = menuZ + (float) Math.sin(ang) * 40f;
        float cy = menuWorld.groundHeight(cx, cz) + 14f;
        float yaw = (float) Math.toDegrees(Math.atan2(menuPeakX - cx, -(menuPeakZ - cz))) + 18f * (float) Math.sin(t * 0.05f);
        camera.setAngles(yaw, 7f + 3f * (float) Math.sin(t * 0.08f));
        camera.setPosition(cx, cy, cz);
        camera.clearEffects();
        menuWorld.update(cx, cz);
        menuWeather.update(dt, WorldGenerator.altitudeMeters(cy));
        particles.update(dt, cx, cy, cz, menuWeather, menuWorld);
        if (soundManager != null) soundManager.updateAmbient(menuWeather);
    }

    private void renderMenu() {
        atm.compute(menuWeather, WorldGenerator.altitudeMeters(camera.getY()));
        renderer.render(menuWorld, camera, atm, menuWeather, menuFx, time, 0f, particles);
        ui.begin(width, height, settings.uiScale);
        menu.draw(ui);
        ui.end();
    }

    private void handleMenuAction(Menu.Action a) {
        switch (a) {
            case NEW_GAME: {
                long seed;
                if (initialSeed != null && !initialSeedUsed) {
                    seed = initialSeed;
                    initialSeedUsed = true;
                } else {
                    seed = new Random().nextLong();
                }
                System.out.println("Nowa gra, seed: " + seed);
                startSession(new Session(seed, settings, Float.NaN, Float.NaN), true);
                break;
            }
            case LOAD_GAME: {
                Session s = SaveGame.load(settings);
                if (s == null) {
                    menu.setMessage("Nie można wczytać zapisu.");
                } else {
                    startSession(s, false);
                    hud.toast("Wczytano zapis gry");
                }
                break;
            }
            case CONTINUE:
                if (session != null) {
                    renderer.clearMeshes();
                    particles.reset();
                    resumePlaying();
                }
                break;
            case SAVE_QUIT:
                if (session != null) SaveGame.save(session, camera);
                settings.save();
                glfwSetWindowShouldClose(window, true);
                break;
            default:
                break;
        }
    }

    private void startSession(Session s, boolean isNew) {
        session = s;
        renderer.clearMeshes();
        particles.reset();
        avalanches = new AvalancheSystem(s.seed);
        buriedTimer = 0f;
        camera.setAngles(s.startYaw, s.startPitch);
        camera.setBaseFov(settings.fov);
        camera.setPosition(s.player.getX(), s.player.getEyeY(), s.player.getZ());
        fx.reset();
        hud.clearToasts();
        collapseT = -1f;
        fade = 0f;
        if (isNew) {
            hud.toast("Obóz bazowy na " + Math.round(s.player.getAltitudeMeters()) + " m. Szczyt czeka...");
            hud.toast("Q - woda, F - jedzenie, Shift - bieg, Spacja - skok, F5 - zapis");
        }
        resumePlaying();
    }

    private void resumePlaying() {
        state = State.PLAYING;
        input.setCaptured(true);
    }

    // ============================================================ rozgrywka

    private void updatePlaying(float dt) {
        if (input.wasPressed(GLFW_KEY_ESCAPE)) {
            if (soundManager != null) soundManager.stopPlayerSounds();
            state = State.PAUSED;
            input.setCaptured(false);
            menu.show(Menu.Screen.PAUSE, true);
            return;
        }

        Session s = session;
        Player p = s.player;
        Vitals v = s.vitals;
        Weather w = s.weather;

        if (input.wasPressed(GLFW_KEY_F3)) {
            settings.showDebug = !settings.showDebug;
            settings.save();
        }
        if (input.wasPressed(GLFW_KEY_F5)) {
            hud.toast(SaveGame.save(s, camera) ? "Gra zapisana" : "Błąd zapisu!");
        }

        boolean collapsing = collapseT >= 0f;
        if (!collapsing) {
            if (input.wasPressed(GLFW_KEY_Q)) hud.toast(v.drink() ? "Łyk wody" : (v.getWaterSips() <= 0 ? "Brak wody!" : "Nie jesteś spragniony"));
            if (input.wasPressed(GLFW_KEY_F)) hud.toast(v.eat() ? "Zjadłeś batonik energetyczny" : (v.getFoodBars() <= 0 ? "Brak jedzenia!" : "Nie jesteś głodny"));

            camera.rotate(input.consumeMouseX() * settings.mouseSensitivity, -input.consumeMouseY() * settings.mouseSensitivity);
            p.update(dt, input, camera, s.world, w, v);
            v.update(dt, p.getAltitudeMeters(), p.getActivity(), p.getSlopeTan(), w, s.isSheltered());
            if (s.isSheltered() && v.restock()) hud.toast("Obóz bazowy: uzupełniono zapasy");
            s.playTime += dt;
            s.recordTrail();

            if (p.consumeFatalFall()) startCollapse("Śmiertelny upadek");
            else if (v.isCollapsed()) startCollapse(v.getCollapseReason());
        } else {
            input.consumeMouseX();
            input.consumeMouseY();
        }

        // lokalna ekspozycja na wiatr (osłonięte kotly vs odslonięte grzbiety)
        exposureTimer -= dt;
        if (exposureTimer <= 0f) {
            exposureTimer = 0.25f;
            w.setExposure(Wind.exposure(s.world, p.getX(), p.getZ(), p.getY(), w.windToX(), w.windToZ()));
        }
        w.update(dt, p.getAltitudeMeters());
        if (soundManager != null) {
            soundManager.updateAmbient(w);
            if (collapseT < 0f) soundManager.updatePlayer(dt, p, v);
            else soundManager.stopPlayerSounds();
        }
        s.world.update(p.getX(), p.getZ());
        camera.setPosition(p.getX(), p.getEyeY(), p.getZ());

        // lawiny (0.2.1): F6 wymusza lawine (test)
        if (input.wasPressed(GLFW_KEY_F6) && !avalanches.forceSpawn(s.world, p.getX(), p.getY(), p.getZ())) {
            hud.toast("Brak stromego stoku nad Tobą (F6)");
        }
        avalanches.update(dt, s.world, w, particles, p.getX(), p.getY(), p.getZ(), collapseT < 0f && !s.isSheltered());
        String avMsg = avalanches.consumeMessage();
        if (avMsg != null) hud.toast(avMsg);
        int avEvent = avalanches.consumeEvent();
        if (avEvent != 0 && soundManager != null) soundManager.playAvalanche(avEvent == 2);
        float avHit = 0f;
        if (collapseT < 0f) {
            avHit = avalanches.hit(p.getX(), p.getY(), p.getZ());
            if (avHit > 0f) {
                v.spend(avHit * 45f * dt);
                p.shove(s.world, avalanches.getHitDirX() * avHit * 14f * dt, avalanches.getHitDirZ() * avHit * 14f * dt);
                buriedTimer += dt * avHit;
                if (buriedTimer > 1.1f) {
                    buriedTimer = 0f;
                    startCollapse("Pogrzebany przez lawinę");
                }
            } else {
                buriedTimer = Math.max(0f, buriedTimer - dt * 0.4f);
            }
        }
        fx.setAvalanche(Math.min(1f, avalanches.rumble(p.getX(), p.getZ()) * 0.7f + avHit));
        particles.update(dt, camera.getX(), camera.getY(), camera.getZ(), w, s.world);

        if (collapseT >= 0f) updateCollapse(dt);
        else fx.update(dt, camera, p, v, w, settings);
    }

    private void startCollapse(String reason) {
        collapseT = 0f;
        collapseRespawned = false;
        collapseReason = reason;
    }

    private void updateCollapse(float dt) {
        collapseT += dt;
        Session s = session;
        // gracz osuwa sie na ziemie: kamera pochyla sie i przechyla
        float t = Math.min(collapseT, 2f);
        camera.setEffects(0f, t * 22f, -t * 28f, 0f, -t * 0.7f, 0f);

        if (collapseT < 2f) fade = collapseT / 2f;
        else if (collapseT < 3.8f) fade = 1f;
        else {
            if (!collapseRespawned) {
                collapseRespawned = true;
                s.player.teleport(s.world, s.baseX, s.baseZ);
                s.vitals.recoverAfterCollapse();
                camera.setAngles(s.startYaw, s.startPitch);
                camera.setPosition(s.player.getX(), s.player.getEyeY(), s.player.getZ());
                fx.reset();
                hud.toast("Obudziłeś się w obozie bazowym. Zapasy uzupełnione.");
            }
            fade = Math.max(0f, 1f - (collapseT - 3.8f) / 1.5f);
            camera.clearEffects();
            if (collapseT >= 5.3f) {
                collapseT = -1f;
                fade = 0f;
            }
        }
    }

    private void updatePaused(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = menuCursor();
        menu.update(dt, input, m[0], m[1]);
        if (menu.consumeSettingsChanged()) applySettings();

        switch (menu.consumeAction()) {
            case RESUME:
                resumePlaying();
                break;
            case QUIT_TO_MAIN:
                enterMenu(true);
                break;
            default:
                break;
        }
    }

    private void renderGame(float dt) {
        Session s = session;
        float alt = s.player.getAltitudeMeters();
        atm.compute(s.weather, alt);
        renderer.render(s.world, camera, atm, s.weather, fx, time, fade, particles);

        ui.begin(width, height, settings.uiScale);
        float hudDt = state == State.PLAYING ? dt : 0f;
        hud.draw(ui, s, camera, settings, hudDt, fps, s.world.getLoadedChunkCount());
        if (collapseT >= 0f && collapseT > 0.8f && collapseT < 4.5f) {
            hud.collapse(ui, collapseReason, Math.min(1f, (collapseT - 0.8f) / 0.8f) * Math.min(1f, (4.5f - collapseT) / 0.6f));
        }
        if (state == State.PAUSED) menu.draw(ui);
        ui.end();
    }

    // ============================================================ opcje

    private void applySettings() {
        camera.setBaseFov(settings.fov);
        glfwSwapInterval(settings.vsync ? 1 : 0);
        menuWorld.setLoadRadius(settings.viewDistance);
        if (session != null) session.world.setLoadRadius(settings.viewDistance);
        if (settings.fullscreen != isFullscreen) applyFullscreen(settings.fullscreen);
        settings.save();
    }

    private void applyFullscreen(boolean full) {
        if (full) {
            int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
            glfwGetWindowPos(window, x, y);
            glfwGetWindowSize(window, w, h);
            savedX = x[0];
            savedY = y[0];
            savedW = w[0];
            savedH = h[0];
            long monitor = glfwGetPrimaryMonitor();
            GLFWVidMode mode = glfwGetVideoMode(monitor);
            if (mode == null) return;
            glfwSetWindowMonitor(window, monitor, 0, 0, mode.width(), mode.height(), mode.refreshRate());
        } else {
            glfwSetWindowMonitor(window, 0L, savedX, savedY, savedW, savedH, GLFW_DONT_CARE);
        }
        isFullscreen = full;
        glfwSwapInterval(settings.vsync ? 1 : 0);
    }

    // ============================================================ sprzatanie

    private void cleanup() {
        settings.save();
        if (soundManager != null) soundManager.close();
        ui.dispose();
        particles.dispose();
        renderer.dispose();
        glfwDestroyWindow(window);
        glfwTerminate();
    }
}
