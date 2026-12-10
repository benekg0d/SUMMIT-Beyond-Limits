package game;

import java.util.Random;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/**
 * Petla gry i maszyna stanow (intro / ladowanie / menu / gra / pauza / ekwipunek / mapa) - spina moduly.
 * <p>0.3.4: logika wydzielona do osobnych klas: {@link GameWindow} (okno, pelny ekran), {@link LoadingFlow} (intro
 * i ekrany ladowania), {@link MenuScene} (swiat w tle menu), {@link PlayController} (rozgrywka, utrata przytomnosci,
 * autozapis), {@link BenchmarkRunner} (--benchmark). Tu zostaje przelaczanie stanow, zapis z miniatura
 * ({@link ThumbnailCapture}), rysowanie i sprzatanie.
 */
public class Game implements LoadingFlow.Host, PlayController.Host {

    private static final String TITLE = "SUMMIT: Beyond Limits " + Version.GAME;

    private enum State { INTRO, LOADING, MENU, PLAYING, PAUSED, INVENTORY, MAP }

    private final Long initialSeed;          // seed z linii polecen (tylko dla pierwszej nowej gry)
    private boolean initialSeedUsed;
    private final boolean benchmark;         // --benchmark: automatyczny test wydajnosci
    private final boolean skipIntro;

    private final GameWindow window = new GameWindow();
    private final Settings settings = new Settings();
    private Input input;
    private Camera camera;
    private Renderer renderer;
    private Ui ui;
    private Hud hud;
    private Menu menu;
    private Assets assets;
    private SoundManager soundManager;       // modul audio jest dodatkiem; logika rozgrywki pozostaje bez zmian
    private ParticleSystem particles;        // snieg, wiatr, wiatr sniezny, czastki lawin (0.2.1)
    private LoadingFlow loading;
    private PlayController play;
    private BenchmarkRunner bench;
    private final MenuScene menuScene = new MenuScene();
    private final InventoryScreen invScreen = new InventoryScreen();     // 0.3.1
    private final MapScreen mapScreen = new MapScreen();
    private final CameraEffects menuFx = new CameraEffects();
    private final Atmosphere atm = new Atmosphere();
    private final ThumbnailCapture thumbCapture = new ThumbnailCapture();

    private State state = State.LOADING;
    private Session session;
    private Runnable afterFade;
    private float menuFade, exitFade = -1f;
    private volatile boolean autosaveFailed;
    private PlayController.SaveKind pendingSave;   // zapis wykonywany po narysowaniu sceny (miniatura bez HUD)
    private boolean thumbRequested;                // odswiez miniature w najblizszej klatce (wejscie do pauzy)

    private float time;
    private float fps = 60f;
    private final PerfStats perf = new PerfStats(240);
    private final DebugInfo dbg = new DebugInfo();
    private float perfTimer;
    private int frameCounter, glErrorsLogged;
    private boolean screenshotRequested;

    public Game(Long seed) {
        this(seed, false);
    }

    public Game(Long seed, boolean benchmark) {
        this(seed, benchmark, false);
    }

    public Game(Long seed, boolean benchmark, boolean skipIntro) {
        this.initialSeed = seed;
        this.benchmark = benchmark;
        this.skipIntro = skipIntro;
    }

    public void run() {
        init();
        loop();
        cleanup();
    }

    // ============================================================ inicjalizacja

    /** Tylko to, co potrzebne do pierwszej klatki: okno, kontekst, czcionki UI. Reszta laduje sie na ekranie ladowania. */
    private void init() {
        settings.load();
        Lang.load(settings.language);
        window.create(TITLE, settings.vsync);
        dbg.gpu = GameWindow.gpuName();
        Log.info("GPU: " + GameWindow.gpuInfo());

        input = new Input(window.handle);
        camera = new Camera();
        camera.setAspect(window.width, window.height);
        camera.setBaseFov(settings.fov);
        window.onResize((w, h) -> {
            if (renderer != null) renderer.resize(w, h);
            camera.setAspect(w, h);
        });
        if (settings.fullscreen) window.applyFullscreen(true, settings.vsync);

        ui = new Ui();
        ui.init();
        assets = new Assets();
        assets.startDecoding();
        Backdrop backdrop = new Backdrop(1337L);
        renderer = new Renderer();
        particles = new ParticleSystem();
        hud = new Hud();
        menu = new Menu(settings, assets);
        soundManager = new SoundManager();
        Thread audio = new Thread(() -> soundManager.preload(LoadingFlow.INTRO_AMBIENT), "intro-audio");
        audio.setDaemon(true);
        audio.start();
        loading = new LoadingFlow(window, settings, assets, backdrop, renderer, particles, soundManager, menuScene, this);
        play = new PlayController(settings, input, camera, hud, soundManager, particles, this);

        menuFx.vignette = 0.35f;
        menuFx.grain = 0.03f;

        Log.info("Rozdzielczosc framebuffera " + window.width + "x" + window.height + ", opcje: preset " + settings.presetName()
                + ", zasieg " + settings.viewDistance + " chunkow, czastki " + Math.round(settings.particleDensity * 100f)
                + "%, detal lodu " + Math.round(settings.iceDetail * 100f) + "%, animacja wiatru " + settings.windAnimation
                + ", VSync " + settings.vsync + ", pelny ekran " + settings.fullscreen + ", jezyk " + Lang.code()
                + ", czcionki " + ui.fontInfo());
        Log.info("Uruchomiono. Log: " + Log.path());

        if (benchmark) {
            loading.initEngineBlocking();
            startBenchmark();
        } else if (settings.showIntro && !skipIntro) {
            loading.startIntro();
            state = State.INTRO;
        } else {
            loading.beginBoot(true);
            state = State.LOADING;
        }
    }

    // ============================================================ petla

    private void loop() {
        double lastTime = glfwGetTime();

        while (!window.shouldClose()) {
            glfwPollEvents();

            double now = glfwGetTime();
            float rawDt = (float) (now - lastTime);
            float dt = Math.min(rawDt, 0.1f);
            lastTime = now;
            if (rawDt > 0f) perf.add(rawDt);
            perfTimer += rawDt;
            if (perfTimer >= 0.5f) { perfTimer = 0f; perf.snapshot(); }
            frameCounter++;
            if (input.wasPressed(GLFW_KEY_F12)) screenshotRequested = true;
            if (dt > 0f) fps += (1f / dt - fps) * 0.1f;
            time += dt;

            if (window.minimized()) {               // okno zminimalizowane
                input.endFrame();
                continue;
            }
            soundManager.syncResources();          // zmiana paczek zasobow - nowe dzwieki (0.3.4)

            if (benchmark) updateBenchmark(dt, rawDt);
            else if (state == State.INTRO) {
                loading.updateIntro(dt, input);
                if (!loading.introActive()) state = State.LOADING;
            }
            else if (state == State.LOADING) loading.updateLoading(dt, input);
            else if (state == State.MENU) updateMenuState(dt);
            else if (state == State.PLAYING) play.update(dt, session);
            else if (state == State.INVENTORY) updateInventory(dt);
            else if (state == State.MAP) updateMap();
            else updatePaused(dt);

            if (state == State.INTRO || state == State.LOADING) loading.render(ui);
            else if (state == State.MENU) renderMenu();
            else renderGame(dt);

            if (frameCounter < 5 || frameCounter % 120 == 0) checkGlError();
            if (screenshotRequested) {
                screenshotRequested = false;
                takeScreenshot();
            }
            window.swap();
            input.endFrame();
        }
        loading.cancel();
    }

    // ============================================================ ladowanie (LoadingFlow.Host)

    @Override public void bootFinished() {
        enterMenu(false, true);
        menuFade = 1f;
    }

    @Override public void sessionLoaded(Session s, boolean isNew) {
        startSession(s, isNew, false);
        if (!isNew) {
            hud.toast(Lang.t("toast.loaded"));
            for (String w : SaveGame.consumeWarnings()) hud.toast(Hud.Kind.WARN, Lang.t("toast.save.warn"), w);
        }
    }

    @Override public void loadAborted(boolean boot, String message) {
        if (boot) {
            window.requestClose();
        } else {
            enterMenu(session != null);
            menu.setMessage(message, 8f);
        }
    }

    /** Ladowanie swiata (nowa gra / wczytanie zapisu). */
    private void beginSessionLoading(boolean isNew, long seed, String slotArg, boolean legacy) {
        loading.beginSession(isNew, seed, slotArg, legacy);
        state = State.LOADING;
        input.setCaptured(false);
        soundManager.stopPlayerSounds();
    }

    // ============================================================ menu glowne

    private void enterMenu(boolean hasSession) {
        enterMenu(hasSession, false);
    }

    /** keepMeshes = true tuz po ekranie ladowania: siatki tla menu sa juz na GPU. */
    private void enterMenu(boolean hasSession, boolean keepMeshes) {
        state = State.MENU;
        soundManager.stopPlayerSounds();
        soundManager.setAmbientGain(1f);
        soundManager.updateAmbient(menuScene.weather);
        input.setCaptured(false);
        if (!keepMeshes) {
            renderer.clearMeshes();
            menuScene.world.markAllDirty();      // siatki tla menu zostaly zwolnione - odbuduj je
        }
        particles.reset();
        menu.show(Menu.Screen.MAIN, hasSession);
    }

    private void updateMenuState(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float uiScale = window.uiScale(settings);
        menu.setViewport(window.width / uiScale, window.height / uiScale);
        menuFade = Math.max(0f, menuFade - dt / 0.8f);

        if (exitFade >= 0f) {                              // wygaszanie przed ladowaniem swiata
            exitFade += dt / 0.25f;
            if (exitFade >= 1f) {
                exitFade = -1f;
                Runnable r = afterFade;
                afterFade = null;
                if (r != null) r.run();
                return;
            }
        } else {
            float[] m = window.uiCursor(input, settings);
            menu.update(dt, input, m[0], m[1]);
            handleMenuAction(menu.consumeAction());
            if (menu.consumeSettingsChanged()) applySettings();
        }
        menuScene.update(dt, time, camera, particles, soundManager);
    }

    private void renderMenu() {
        menuScene.render(renderer, camera, atm, menuFx, time, particles);
        ui.begin(window.width, window.height, settings.uiScale);
        menu.draw(ui);
        float black = Math.max(menuFade, Math.max(0f, exitFade));
        if (black > 0.002f) ui.rect(0, 0, ui.vw(), ui.vh(), Ui.argb(Math.round(255 * Math.min(1f, black)), 0, 0, 0));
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
                Log.info("Nowa gra, seed: " + seed);
                final long fs = seed;
                exitFade = 0f;
                afterFade = () -> beginSessionLoading(true, fs, null, false);
                break;
            }
            case LOAD_GAME:
                exitFade = 0f;
                afterFade = () -> beginSessionLoading(false, 0L, null, false);
                break;
            case LOAD_SLOT: {
                final String id = menu.consumeArg();
                exitFade = 0f;
                afterFade = () -> beginSessionLoading(false, 0L, id, false);
                break;
            }
            case IMPORT_LEGACY: {
                final String file = menu.consumeArg();
                exitFade = 0f;
                afterFade = () -> beginSessionLoading(false, 0L, file, true);
                break;
            }
            case CONTINUE:
                if (session != null) {
                    renderer.clearMeshes();
                    session.world.markAllDirty();
                    particles.reset();
                    camera.setAngles(session.startYaw, session.startPitch);   // widok sprzed wyjscia do menu (0.3.4)
                    resumePlaying();
                }
                break;
            case SAVE_QUIT:
                // kamera pokazuje teraz tlo menu - zapisujemy kierunek patrzenia z chwili wyjscia z gry (startYaw/Pitch)
                if (session != null) executeSave(PlayController.SaveKind.QUIT);
                settings.save();
                window.requestClose();
                break;
            default:
                break;
        }
    }

    private void startSession(Session s, boolean isNew, boolean clearMeshes) {
        session = s;
        if (clearMeshes) {
            renderer.clearMeshes();
            particles.reset();
        }
        play.start(s, isNew, !clearMeshes);
        resumePlaying();
    }

    private void resumePlaying() {
        state = State.PLAYING;
        input.setCaptured(true);
    }

    // ============================================================ rozgrywka (PlayController.Host)

    @Override public void pause() {
        state = State.PAUSED;
        input.setCaptured(false);
        menu.show(Menu.Screen.PAUSE, true);
        menu.setInfoLine(Lang.f("pause.info", session.seed, Version.GAME, Version.WORLD_GEN));
        thumbRequested = true;                     // miniatura na wypadek "Zapisz i wyjdz" z menu glownego
    }

    @Override public void openInventory(boolean depot) {
        soundManager.stopPlayerSounds();
        state = State.INVENTORY;
        input.setCaptured(false);
        invScreen.reset();
        invScreen.setDepotTab(depot);
    }

    @Override public void openMap() {
        soundManager.stopPlayerSounds();
        state = State.MAP;
        input.setCaptured(false);
        mapScreen.open();
    }

    @Override public void requestSave(PlayController.SaveKind kind) {
        pendingSave = kind;                        // wykonanie w renderGame(), po narysowaniu sceny
    }

    /** Zapis gry; miniatura z ostatniej przechwyconej klatki ({@link Session#thumbnail}). */
    private void executeSave(PlayController.SaveKind kind) {
        if (session == null) return;
        switch (kind) {
            case AUTO:
                SaveGame.saveAsync(session, camera, ok -> { if (!ok) autosaveFailed = true; });
                hud.toast(Hud.Kind.INFO, Lang.t("toast.autosave"), "");
                break;
            case PAUSE_MENU: {
                boolean ok = SaveGame.save(session, camera);
                menu.setMessage(Lang.t(ok ? "toast.saved" : "toast.savefail"));
                break;
            }
            case QUIT:
                SaveGame.save(session, null);
                break;
            default: {
                boolean ok = SaveGame.save(session, camera);
                hud.toast(ok ? Hud.Kind.SUCCESS : Hud.Kind.ERROR, Lang.t(ok ? "toast.saved" : "toast.savefail"));
                play.resetAutosaveTimer();
                break;
            }
        }
    }

    private void updateMap() {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = window.uiCursor(input, settings);
        float scale = window.uiScale(settings);
        if (mapScreen.update(input, m[0], m[1], window.width / scale, window.height / scale, session)) resumePlaying();
    }

    private void updateInventory(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = window.uiCursor(input, settings);
        float scale = window.uiScale(settings);
        Session s = session;
        boolean close = invScreen.update(dt, input, m[0], m[1], window.width / scale, window.height / scale, s, s.weather);
        String expMsg;
        while ((expMsg = s.exp.consumeMessage()) != null) hud.toast(expMsg);
        if (close) resumePlaying();
    }

    private void updatePaused(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = window.uiCursor(input, settings);
        menu.update(dt, input, m[0], m[1]);
        if (menu.consumeSettingsChanged()) applySettings();
        if (menu.screen() == Menu.Screen.PAUSE && input.wasPressed(GLFW_KEY_C)) {
            window.setClipboard(String.valueOf(session.seed));
            menu.setMessage(Lang.f("msg.seed_copied", session.seed));
        }

        switch (menu.consumeAction()) {
            case RESUME:
                resumePlaying();
                break;
            case QUIT_TO_MAIN:
                session.startYaw = camera.getYaw();          // do "Kontynuuj" i "Zapisz i wyjdz" z menu glownego
                session.startPitch = camera.getPitch();
                enterMenu(true);
                break;
            case SAVE_NOW:
                requestSave(PlayController.SaveKind.PAUSE_MENU);
                break;
            default:
                break;
        }
    }

    private void renderGame(float dt) {
        Session s = session;
        float alt = s.player.getAltitudeMeters();
        atm.compute(s.weather, alt);
        renderer.render(s.world, camera, atm, s.weather, play.fx, time, play.fade(), particles, benchmark ? null : play.playerModel);

        // miniatura zapisu: scena 3D bez HUD i menu (0.3.4)
        if ((pendingSave != null || thumbRequested) && (play.sceneVisible() || s.thumbnail == null)) {
            game.save.Thumbnail.Image t = thumbCapture.capture(window.width, window.height);
            if (t != null) s.thumbnail = t;
        }
        thumbRequested = false;

        ui.begin(window.width, window.height, settings.uiScale);
        float hudDt = state == State.PLAYING ? dt : 0f;
        if (settings.showDebug) fillDebug(s);
        if (state != State.INVENTORY && state != State.MAP) hud.draw(ui, s, camera, settings, hudDt, dbg);
        play.drawCollapse(ui);
        if (state == State.INVENTORY) {
            float[] m = window.uiCursor(input, settings);
            invScreen.draw(ui, s, s.weather, m[0], m[1]);
        }
        if (state == State.MAP) {
            float[] m = window.uiCursor(input, settings);
            mapScreen.draw(ui, s, camera.getYaw(), m[0], m[1]);
        }
        if (state == State.PAUSED) menu.draw(ui);
        ui.end();

        if (pendingSave != null) {
            PlayController.SaveKind k = pendingSave;
            pendingSave = null;
            executeSave(k);
        }
        if (autosaveFailed) { autosaveFailed = false; hud.toast(Hud.Kind.ERROR, Lang.t("toast.savefail")); }
    }

    // ============================================================ narzedzia testerow

    private void fillDebug(Session s) {
        dbg.fps = perf.avgFps();
        dbg.fps1Low = perf.lowFps();
        dbg.frameAvgMs = perf.avgMs;
        dbg.frameP99Ms = perf.p99Ms;
        dbg.frameMaxMs = perf.maxMs;
        dbg.chunks = s.world.getLoadedChunkCount();
        dbg.chunksDrawn = renderer.getDrawnChunks();
        dbg.vertices = renderer.getVertexTotal();
        dbg.vramMb = (int) (dbg.vertices * MeshBuilder.FLOATS_PER_VERTEX * 4L / (1024 * 1024));
        dbg.particles = particles.activeCount();
        AvalancheSystem av = play.avalanches();
        dbg.avalanches = av != null ? av.activeCount() : 0;
        float[] head = av != null ? av.debugHead() : null;
        if (head != null) {
            dbg.avDist = (float) Math.hypot(head[0] - s.player.getX(), head[1] - s.player.getZ());
            dbg.avSpeed = head[3];
        }
    }

    private void checkGlError() {
        if (glErrorsLogged >= 20) return;
        int err = glGetError();
        if (err != 0) {
            glErrorsLogged++;
            Log.warn("Blad OpenGL 0x" + Integer.toHexString(err) + " (klatka " + frameCounter + ", stan " + state + ")");
        }
    }

    private void takeScreenshot() {
        String tag = session != null ? "seed" + session.seed : "menu";
        String path = Screenshot.save(window.width, window.height, tag);
        if (path == null) return;
        String where = session != null && state != State.MENU
                ? String.format(" seed=%d XYZ=%.1f %.1f %.1f", session.seed, session.player.getX(), session.player.getY(), session.player.getZ())
                : "";
        Log.info("Zrzut ekranu: " + path + where);
        if (state == State.MENU) menu.setMessage(Lang.f("toast.screenshot", path));
        else hud.toast(Lang.f("toast.screenshot", path));
    }

    // ============================================================ benchmark (--benchmark)

    private void startBenchmark() {
        Log.info("=== TRYB BENCHMARK: 3 x " + (int) BenchmarkRunner.PHASE_S + " s, seed 8848, VSync wylaczony ===");
        settings.vsync = false;
        window.setVsync(false);
        startSession(new Session(8848L, settings, Float.NaN, Float.NaN), false, true);
        bench = new BenchmarkRunner();
    }

    private void updateBenchmark(float dt, float rawDt) {
        if (input.wasPressed(GLFW_KEY_ESCAPE)) {
            Log.warn("Benchmark przerwany przez gracza (Esc) - wyniki niekompletne.");
            window.requestClose();
            return;
        }
        if (bench.update(dt, rawDt, session, camera, play, particles, renderer, settings)) {
            bench.finish(dbg.gpu, window.width, window.height, settings);
            window.requestClose();
        }
    }

    // ============================================================ opcje

    private void applySettings() {
        camera.setBaseFov(settings.fov);
        renderer.setQuality(settings.windAnimation, settings.iceDetail);
        particles.setDensity(settings.particleDensity);
        window.setVsync(settings.vsync);
        if (menuScene.world != null) menuScene.world.setLoadRadius(settings.viewDistance);
        if (session != null) session.world.setLoadRadius(settings.viewDistance);
        if (settings.fullscreen != window.isFullscreen()) window.applyFullscreen(settings.fullscreen, settings.vsync);
        settings.save();
    }

    // ============================================================ sprzatanie

    private void cleanup() {
        Log.info("Zamykanie gry.");
        settings.save();
        soundManager.close();
        loading.cancel();
        menu.dispose();
        thumbCapture.release();
        ItemIcons.dispose();
        UiAssets.dispose();
        if (assets != null) assets.dispose();
        ui.dispose();
        particles.dispose();
        renderer.dispose();
        window.destroy();
    }
}
