package game;

import game.items.ItemType;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;

import java.util.List;
import java.util.Random;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/** Okno, petla gry, maszyna stanow (menu / gra / pauza) i spinanie modulow. */
public class Game {

    private static final String TITLE = "SUMMIT: Beyond Limits " + Version.GAME;
    private static final long MENU_SEED = 8848L;

    private enum State { INTRO, LOADING, MENU, PLAYING, PAUSED, INVENTORY, MAP }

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
    private static Expedition ex0(Session s) { return s.exp; }
    private float autosaveTimer;
    private volatile boolean autosaveFailed;
    private Assets assets;
    private Backdrop backdrop;
    private Intro intro;
    private LoadingScreen loadingScreen;
    private Loader loader;
    private Runnable afterLoad, afterFade;
    private boolean bootLoading, introAmbient;
    private float ambientGain, menuFade, exitFade = -1f, enterFade;
    private boolean skipIntro;
    // Modul audio jest dodatkiem; logika rozgrywki pozostaje bez zmian.
    private SoundManager soundManager;
    private ParticleSystem particles;       // snieg, wiatr, wiatr sniezny, czastki lawin (0.2.1)
    private AvalancheSystem avalanches;     // lawiny aktualnej sesji
    private float exposureTimer;
    private float buriedTimer;
    private final CameraEffects fx = new CameraEffects();
    private final PlayerModel playerModel = new PlayerModel();       // postac gracza w widoku FPS (0.3.3)
    private final CameraEffects menuFx = new CameraEffects();
    private final Atmosphere atm = new Atmosphere();

    private State state = State.LOADING;
    private final InventoryScreen invScreen = new InventoryScreen();     // 0.3.1
    private final MapScreen mapScreen = new MapScreen();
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

    private static final float BENCH_PHASE_S = 20f;

    private final boolean benchmark;                          // --benchmark: automatyczny test wydajnosci
    private final PerfStats perf = new PerfStats(240);
    private final DebugInfo dbg = new DebugInfo();
    private float perfTimer;
    private int frameCounter, glErrorsLogged;
    private boolean screenshotRequested;

    private float benchT;
    private int benchPhase = -1;
    private boolean benchAvalancheDone;
    private final PerfStats[] benchStats = {new PerfStats(60000), new PerfStats(60000), new PerfStats(60000)};
    private final long[] benchVerts = new long[3];
    private final int[] benchParticles = new int[3];
    private final int[] benchChunks = new int[3];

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

    private static final String INTRO_AMBIENT = "ambient/mountain_wind.mp3";
    private static final String[] PRELOAD_SOUNDS = {
        "ambient/mountain_wind.mp3", "ambient/winter_wind.mp3", "ambient/blizzard_ambience.mp3", "ambient/snow_fall.mp3",
        "ambient/ice_shattering.mp3", "player/fast_breathing.mp3", "player/panicked_breathing.mp3",
        "player/footstep1.mp3", "player/footstep2.mp3", "player/footstep3.mp3", "player/footstep4.mp3", "player/footstep5.mp3"
    };

    /** Tylko to, co potrzebne do pierwszej klatki: okno, kontekst, czcionki UI. Reszta laduje sie na ekranie ladowania. */
    private void init() {
        settings.load();
        Lang.load(settings.language);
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
        glClearColor(0f, 0f, 0f, 1f);                 // bez bialego mignieca przed pierwsza klatka
        glClear(GL_COLOR_BUFFER_BIT);
        glfwSwapBuffers(window);
        dbg.gpu = String.valueOf(glGetString(GL_RENDERER));
        Log.info("GPU: " + glGetString(GL_VENDOR) + " | " + glGetString(GL_RENDERER) + " | OpenGL " + glGetString(GL_VERSION)
                + " | GLSL " + glGetString(GL_SHADING_LANGUAGE_VERSION));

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

        glfwSetFramebufferSizeCallback(window, (w, fbWidth, fbHeight) -> {
            width = fbWidth;
            height = fbHeight;
            if (fbHeight > 0 && fbWidth > 0) {
                glViewport(0, 0, fbWidth, fbHeight);
                if (renderer != null) renderer.resize(fbWidth, fbHeight);
                camera.setAspect(fbWidth, fbHeight);
            }
        });
        glfwSetWindowSizeCallback(window, (w, nw, nh) -> {
            if (nw > 0 && nh > 0) {
                winW = nw;
                winH = nh;
            }
        });

        if (settings.fullscreen) applyFullscreen(true);

        ui = new Ui();
        ui.init();
        assets = new Assets();
        assets.startDecoding();
        backdrop = new Backdrop(1337L);
        loadingScreen = new LoadingScreen(assets, backdrop);
        renderer = new Renderer();
        particles = new ParticleSystem();
        hud = new Hud();
        menu = new Menu(settings, assets);
        soundManager = new SoundManager();
        Thread audio = new Thread(() -> soundManager.preload(INTRO_AMBIENT), "intro-audio");
        audio.setDaemon(true);
        audio.start();

        menuFx.vignette = 0.35f;
        menuFx.grain = 0.03f;

        Log.info("Rozdzielczosc framebuffera " + width + "x" + height + ", opcje: preset " + settings.presetName()
                + ", zasieg " + settings.viewDistance + " chunkow, czastki " + Math.round(settings.particleDensity * 100f)
                + "%, detal lodu " + Math.round(settings.iceDetail * 100f) + "%, animacja wiatru " + settings.windAnimation
                + ", VSync " + settings.vsync + ", pelny ekran " + settings.fullscreen + ", jezyk " + Lang.code());
        Log.info("Uruchomiono. Log: " + Log.path());

        if (benchmark) {
            initEngineBlocking();
            startBenchmark();
        } else if (settings.showIntro && !skipIntro) {
            intro = new Intro(assets, backdrop);
            state = State.INTRO;
        } else {
            beginBootLoading(true);
        }
    }

    /** Synchroniczna inicjalizacja silnika - tylko dla --benchmark (bez ekranow startowych). */
    private void initEngineBlocking() {
        renderer.init(width, height);
        particles.init();
        renderer.setQuality(settings.windAnimation, settings.iceDetail);
        particles.setDensity(settings.particleDensity);
        assets.startDecoding();
        createMenuWorld(null);
        List<Renderer.Prepared> prep = Renderer.prepareMeshes(menuWorld, menuX, menuZ, null);
        renderer.adoptPrepared(prep, new int[]{0}, Long.MAX_VALUE);
    }

    /** Swiat w tle menu: powolny przelot nad masywem. Czysto CPU - dziala w watku tla. */
    private void createMenuWorld(Loader.Task t) {
        menuWorld = new World(MENU_SEED);
        menuWorld.setLoadRadius(settings.viewDistance);
        if (t != null) t.progress(0.2f);
        menuWeather = new Weather(MENU_SEED);
        WorldGenerator gen = menuWorld.getGenerator();
        EverestRegion.Waypoint c2 = gen.region().waypoint("camp2");     // tlo menu: Oboz II w Dolinie Milczenia
        float[] spawn = {c2.x, c2.z};
        if (t != null) t.progress(0.55f);
        float[] peak = gen.region().summit();
        menuX = spawn[0];
        menuZ = spawn[1];
        menuPeakX = peak[0];
        menuPeakZ = peak[1];
        menuBaseY = gen.groundHeight(menuX, menuZ);
        menuWorld.preload(menuX, menuZ, 4);
        if (t != null) t.progress(1f);
    }

    // ============================================================ ladowanie startowe

    /** Plan ladowania po starcie: shadery -> efekty -> tekstury -> dzwiek -> teren menu -> siatki -> koniec. */
    private void beginBootLoading(boolean fromBlack) {
        final List<Renderer.Prepared>[] prep = new List[1];
        final int[] cursor = {0};
        final int[] step = {0};
        loader = new Loader();
        loader.addGl("shaders", "loading.shaders", 3f, t -> {
            renderer.initShaders();
            return true;
        });
        loader.addGl("postprocess", "loading.post", 2f, t -> {
            if (step[0] == 0) {
                renderer.initPost(width, height);
                step[0] = 1;
                t.progress(0.5f);
                return false;
            }
            particles.init();
            renderer.setQuality(settings.windAnimation, settings.iceDetail);
            particles.setDensity(settings.particleDensity);
            return true;
        });
        loader.addGl("textures", "loading.textures", 2f, t -> {
            assets.pump();
            t.progress((assets.studio != null ? 1f : 0f) / 3f + (assets.logo != null ? 1f : 0f) / 3f + (assets.emblem != null ? 1f : 0f) / 3f);
            return assets.allSettled();
        });
        loader.addWorker("audio", "loading.audio", 3f, t -> {
            for (int i = 0; i < PRELOAD_SOUNDS.length; i++) {
                if (t.cancelled()) return;
                soundManager.preload(PRELOAD_SOUNDS[i]);
                t.progress((i + 1f) / PRELOAD_SOUNDS.length);
                t.detail((i + 1) + " / " + PRELOAD_SOUNDS.length);
            }
        });
        loader.addWorker("terrain", "loading.terrain", 4f, t -> createMenuWorld(t));
        loader.addWorker("meshes", "loading.meshes", 7f, t -> prep[0] = Renderer.prepareMeshes(menuWorld, menuX, menuZ, t));
        loader.addGl("upload", "loading.upload", 2f, t -> {
            boolean done = renderer.adoptPrepared(prep[0], cursor, 6_000_000L);
            t.progress(prep[0].isEmpty() ? 1f : (float) cursor[0] / prep[0].size());
            return done;
        });
        loader.addGl("finalize", "loading.finalize", 1f, t -> {
            soundManager.updateAmbient(menuWeather);
            return true;
        });
        bootLoading = true;
        afterLoad = () -> {
            enterMenu(false, true);
            menuFade = 1f;
        };
        loadingScreen.start(loader, "loading.title", fromBlack);
        state = State.LOADING;
    }

    /** Ladowanie swiata (nowa gra / wczytanie zapisu): teren i pogoda w tle, siatki na GPU w malych krokach. */
    @SuppressWarnings("unchecked")
    private void beginSessionLoading(final boolean isNew, final long seed) {
        beginSessionLoading(isNew, seed, null, false);
    }

    /** slotArg: id zapisu (wczytanie) albo sciezka slot1.properties (import 0.3.1, gdy legacy = true). */
    @SuppressWarnings("unchecked")
    private void beginSessionLoading(final boolean isNew, final long seed, final String slotArg, final boolean legacy) {
        final Session[] box = new Session[1];
        final List<Renderer.Prepared>[] prep = new List[1];
        final int[] cursor = {-1};
        loader = new Loader();
        loader.addWorker("session", "loading.terrain", 6f, t -> {
            Session s;
            if (isNew) {
                s = new Session(seed, settings, Float.NaN, Float.NaN, t);
            } else {
                t.detail(Lang.t("loading.save"));
                s = legacy ? LegacySave.importFile(java.nio.file.Paths.get(slotArg), settings)
                        : (slotArg == null ? SaveGame.load(settings) : SaveGame.load(settings, slotArg));
                if (s == null) {
                    String err = legacy ? LegacySave.consumeError() : SaveGame.consumeError();
                    throw new IllegalStateException(err != null ? err : Lang.t("msg.load_failed"));
                }
            }
            box[0] = s;
        });
        loader.addWorker("meshes", "loading.meshes", 8f, t ->
                prep[0] = Renderer.prepareMeshes(box[0].world, box[0].player.getX(), box[0].player.getZ(), t));
        loader.addGl("upload", "loading.upload", 2f, t -> {
            if (cursor[0] < 0) {                       // stary swiat (i siatki menu) zwalniamy dopiero tu
                renderer.clearMeshes();
                particles.reset();
                cursor[0] = 0;
            }
            boolean done = renderer.adoptPrepared(prep[0], cursor, 6_000_000L);
            t.progress(prep[0].isEmpty() ? 1f : (float) cursor[0] / prep[0].size());
            return done;
        });
        bootLoading = false;
        afterLoad = () -> {
            startSession(box[0], isNew, false);
            if (!isNew) {
                hud.toast(Lang.t("toast.loaded"));
                for (String w : SaveGame.consumeWarnings()) hud.toast(Hud.Kind.WARN, Lang.t("toast.save.warn"), w);
            }
        };
        loadingScreen.start(loader, isNew ? "loading.title.new" : "loading.title.load", true);
        state = State.LOADING;
        input.setCaptured(false);
        if (soundManager != null) soundManager.stopPlayerSounds();
    }

    private void updateIntro(float dt) {
        assets.pump();
        intro.update(dt, input);
        if (!introAmbient && soundManager.isLoaded(INTRO_AMBIENT)) {
            soundManager.setAmbientGain(0f);
            soundManager.startAmbient(INTRO_AMBIENT);
            introAmbient = true;
        }
        if (introAmbient) {
            ambientGain = intro.audioGain();
            soundManager.setAmbientGain(ambientGain);
        }
        if (intro.isFinished()) {
            boolean skipped = intro.wasSkipped();
            intro = null;
            beginBootLoading(skipped);
        }
    }

    private void updateLoading(float dt) {
        assets.pump();
        loader.update(8_000_000L);
        loadingScreen.update(dt);
        if (introAmbient && ambientGain < 1f) {
            ambientGain = Math.min(1f, ambientGain + dt / 1.4f);
            soundManager.setAmbientGain(ambientGain);
        }
        if (loadingScreen.failed()) {
            if (input.wasPressed(GLFW_KEY_ESCAPE)) {
                String msg = loader.errorMessage();
                if (bootLoading) {
                    glfwSetWindowShouldClose(window, true);
                } else {
                    enterMenu(session != null);
                    menu.setMessage(msg, 8f);
                }
            }
            return;
        }
        if (loadingScreen.readyToLeave() && afterLoad != null) {
            Runnable r = afterLoad;
            afterLoad = null;
            r.run();
        }
    }

    private void renderBoot(boolean intro) {
        glClearColor(0f, 0f, 0f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        ui.begin(width, height, 1f);
        if (intro) this.intro.draw(ui);
        else loadingScreen.draw(ui);
        ui.end();
    }

    // ============================================================ petla

    private void loop() {
        double lastTime = glfwGetTime();

        while (!glfwWindowShouldClose(window)) {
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

            if (width <= 0 || height <= 0) {       // okno zminimalizowane
                input.endFrame();
                continue;
            }

            if (benchmark) updateBenchmark(dt, rawDt);
            else if (state == State.INTRO) updateIntro(dt);
            else if (state == State.LOADING) updateLoading(dt);
            else if (state == State.MENU) updateMenuState(dt);
            else if (state == State.PLAYING) updatePlaying(dt);
            else if (state == State.INVENTORY) updateInventory(dt);
            else if (state == State.MAP) updateMap(dt);
            else updatePaused(dt);

            if (state == State.INTRO) renderBoot(true);
            else if (state == State.LOADING) renderBoot(false);
            else if (state == State.MENU) renderMenu();
            else renderGame(dt);

            if (frameCounter < 5 || frameCounter % 120 == 0) checkGlError();
            if (screenshotRequested) {
                screenshotRequested = false;
                takeScreenshot();
            }
            glfwSwapBuffers(window);
            input.endFrame();
        }
        if (loader != null) loader.cancel();
    }

    // ============================================================ menu glowne

    private void enterMenu(boolean hasSession) {
        enterMenu(hasSession, false);
    }

    /** keepMeshes = true tuz po ekranie ladowania: siatki tla menu sa juz na GPU. */
    private void enterMenu(boolean hasSession, boolean keepMeshes) {
        state = State.MENU;
        if (soundManager != null) {
            soundManager.stopPlayerSounds();
            soundManager.setAmbientGain(1f);
            soundManager.updateAmbient(menuWeather);
        }
        input.setCaptured(false);
        if (!keepMeshes) {
            renderer.clearMeshes();
            menuWorld.markAllDirty();      // siatki tla menu zostaly zwolnione - odbuduj je
        }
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
        float uiScale = height / 720f * settings.uiScale;
        menu.setViewport(width / uiScale, height / uiScale);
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
            float[] m = menuCursor();
            menu.update(dt, input, m[0], m[1]);
            handleMenuAction(menu.consumeAction());
            if (menu.consumeSettingsChanged()) applySettings();
        }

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
                System.out.println("Nowa gra, seed: " + seed);
                final long fs = seed;
                exitFade = 0f;
                afterFade = () -> beginSessionLoading(true, fs);
                break;
            }
            case LOAD_GAME:
                exitFade = 0f;
                afterFade = () -> beginSessionLoading(false, 0L);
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
        startSession(s, isNew, true);
    }

    private void startSession(Session s, boolean isNew, boolean clearMeshes) {
        session = s;
        if (clearMeshes) {
            renderer.clearMeshes();
            particles.reset();
        }
        avalanches = new AvalancheSystem(s.seed);
        buriedTimer = 0f;
        camera.setAngles(s.startYaw, s.startPitch);
        camera.setBaseFov(settings.fov);
        camera.setPosition(s.player.getX(), s.player.getEyeY(), s.player.getZ());
        playerModel.reset();
        playerModel.update(0f, s.player, camera, s.exp);
        fx.reset();
        hud.clearToasts();
        collapseT = -1f;
        fade = clearMeshes ? 0f : 1f;                      // po ekranie ladowania: wejscie z czerni
        enterFade = clearMeshes ? 0f : 1f;
        if (soundManager != null) soundManager.setAmbientGain(1f);
        if (isNew) {
            hud.toast(Lang.f("toast.basecamp", Math.round(s.player.getAltitudeMeters())));
            hud.toast(Lang.t("toast.controls"));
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
            menu.setInfoLine(Lang.f("pause.info", session.seed, Version.GAME, Version.WORLD_GEN));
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
        if (settings.showDebug && input.wasPressed(GLFW_KEY_F8)) {          // tryb deweloperski: po 1 sztuce przedmiotow z modow
            int given = ex0(s).giveModItems();
            hud.toast(Hud.Kind.INFO, "F8", Lang.f("toast.dev.give", given));
        }
        if (input.wasPressed(GLFW_KEY_F5)) {
            { boolean okSave = SaveGame.save(s, camera); hud.toast(okSave ? Hud.Kind.SUCCESS : Hud.Kind.ERROR, Lang.t(okSave ? "toast.saved" : "toast.savefail")); }
            autosaveTimer = 0f;
        }
        if (settings.autosaveMinutes > 0 && state == State.PLAYING && collapseT < 0f) {
            autosaveTimer += dt;
            if (autosaveTimer >= settings.autosaveMinutes * 60f) {
                autosaveTimer = 0f;
                SaveGame.saveAsync(s, camera, ok -> { if (!ok) autosaveFailed = true; });
                hud.toast(Hud.Kind.INFO, Lang.t("toast.autosave"), "");
            }
        }
        if (autosaveFailed) { autosaveFailed = false; hud.toast(Hud.Kind.ERROR, Lang.t("toast.savefail")); }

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
        playerModel.update(dt, p, camera, s.exp);          // postac gracza (0.3.3)

        // lawiny (0.2.1): F6 wymusza lawine (test)
        if (input.wasPressed(GLFW_KEY_F6) && !avalanches.forceSpawn(s.world, p.getX(), p.getY(), p.getZ())) {
            hud.toast(Hud.Kind.WARN, Lang.t("toast.nosteep"));
        }
        avalanches.update(dt, s.world, w, particles, p.getX(), p.getY(), p.getZ(), collapseT < 0f && !s.isSheltered());
        String avMsg = avalanches.consumeMessage();
        if (avMsg != null) hud.toast(avMsg);
        int avEvent = avalanches.consumeEvent();
        if (avEvent != 0 && soundManager != null) soundManager.playAvalanche(avEvent == 2);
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

        if (collapseT >= 0f) updateCollapse(dt);
        else fx.update(dt, camera, p, v, w, settings);
    }

    /** Klawisze wyprawy (0.3.1): ekwipunek, szybki dostep, namiot, liny, tlen, kuchenka. */
    private void handleExpeditionKeys(Session s, Weather w) {
        Expedition ex = s.exp;
        if (input.wasPressed(GLFW_KEY_I) || input.wasPressed(GLFW_KEY_TAB)) { openInventory(false); return; }
        if (input.wasPressed(GLFW_KEY_E)) {
            if (ex.activeDepot(s, null) != null) { openInventory(true); return; }
            ex.pickupNearby(s);
        }
        if (input.wasPressed(GLFW_KEY_M)) { openMap(); return; }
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
    }

    private void openInventory(boolean depot) {
        if (soundManager != null) soundManager.stopPlayerSounds();
        state = State.INVENTORY;
        input.setCaptured(false);
        invScreen.reset();
        invScreen.setDepotTab(depot);
    }

    private void openMap() {
        if (soundManager != null) soundManager.stopPlayerSounds();
        state = State.MAP;
        input.setCaptured(false);
        mapScreen.open();
    }

    private void updateMap(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = menuCursor();
        float scale = height / 720f * settings.uiScale;
        if (mapScreen.update(input, m[0], m[1], width / scale, height / scale, session)) resumePlaying();
    }

    private void updateInventory(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = menuCursor();
        float scale = height / 720f * settings.uiScale;
        Session s = session;
        boolean close = invScreen.update(dt, input, m[0], m[1], width / scale, height / scale, s, s.weather);
        String expMsg;
        while ((expMsg = s.exp.consumeMessage()) != null) hud.toast(expMsg);
        if (close) resumePlaying();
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

    private void updatePaused(float dt) {
        input.consumeMouseX();
        input.consumeMouseY();
        float[] m = menuCursor();
        menu.update(dt, input, m[0], m[1]);
        if (menu.consumeSettingsChanged()) applySettings();
        if (menu.screen() == Menu.Screen.PAUSE && input.wasPressed(GLFW_KEY_C)) {
            glfwSetClipboardString(window, String.valueOf(session.seed));
            menu.setMessage(Lang.f("msg.seed_copied", session.seed));
        }

        switch (menu.consumeAction()) {
            case RESUME:
                resumePlaying();
                break;
            case QUIT_TO_MAIN:
                enterMenu(true);
                break;
            case SAVE_NOW: {
                boolean ok = SaveGame.save(session, camera);
                menu.setMessage(Lang.t(ok ? "toast.saved" : "toast.savefail"));
                break;
            }
            default:
                break;
        }
    }

    private void renderGame(float dt) {
        Session s = session;
        float alt = s.player.getAltitudeMeters();
        atm.compute(s.weather, alt);
        renderer.render(s.world, camera, atm, s.weather, fx, time, fade, particles, benchmark ? null : playerModel);

        ui.begin(width, height, settings.uiScale);
        float hudDt = state == State.PLAYING ? dt : 0f;
        if (settings.showDebug) fillDebug(s);
        if (state != State.INVENTORY && state != State.MAP) hud.draw(ui, s, camera, settings, hudDt, dbg);
        if (collapseT >= 0f && collapseT > 0.8f && collapseT < 4.5f) {
            hud.collapse(ui, collapseReason, Math.min(1f, (collapseT - 0.8f) / 0.8f) * Math.min(1f, (4.5f - collapseT) / 0.6f));
        }
        if (state == State.INVENTORY) {
            float[] m = menuCursor();
            invScreen.draw(ui, s, s.weather, m[0], m[1]);
        }
        if (state == State.MAP) {
            float[] m = menuCursor();
            mapScreen.draw(ui, s, camera.getYaw(), m[0], m[1]);
        }
        if (state == State.PAUSED) menu.draw(ui);
        ui.end();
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
        dbg.avalanches = avalanches != null ? avalanches.activeCount() : 0;
        float[] head = avalanches != null ? avalanches.debugHead() : null;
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
        String path = Screenshot.save(width, height, tag);
        if (path == null) return;
        String where = session != null && state != State.MENU
                ? String.format(" seed=%d XYZ=%.1f %.1f %.1f", session.seed, session.player.getX(), session.player.getY(), session.player.getZ())
                : "";
        Log.info("Zrzut ekranu: " + path + where);
        if (state == State.MENU) menu.setMessage(Lang.f("toast.screenshot", path));
        else hud.toast(Lang.f("toast.screenshot", path));
    }

    // ============================================================ benchmark (--benchmark)

    /**
     * Automatyczny test wydajnosci: 3 fazy po 20 s (czyste niebo, zamiec, zamiec + lawina), kamera lata
     * po stalej trasie nad obozem (seed 8848). Ustawienia jakosci - takie jak w opcjach gry; VSync wylaczony.
     * Wyniki: logs/latest.log i logs/benchmark.txt. Uruchomienie: ./gradlew run --args="--benchmark"
     */
    private void startBenchmark() {
        Log.info("=== TRYB BENCHMARK: 3 x " + (int) BENCH_PHASE_S + " s, seed 8848, VSync wylaczony ===");
        settings.vsync = false;
        glfwSwapInterval(0);
        startSession(new Session(8848L, settings, Float.NaN, Float.NaN), false);
        benchT = 0f;
        benchPhase = -1;
        benchAvalancheDone = false;
    }

    private void updateBenchmark(float dt, float rawDt) {
        if (input.wasPressed(GLFW_KEY_ESCAPE)) {
            Log.warn("Benchmark przerwany przez gracza (Esc) - wyniki niekompletne.");
            glfwSetWindowShouldClose(window, true);
            return;
        }
        Session s = session;
        Weather w = s.weather;
        benchT += dt;
        int phase = Math.min(2, (int) (benchT / BENCH_PHASE_S));
        if (phase != benchPhase) {
            benchPhase = phase;
            w.load(phase == 0 ? Weather.Type.CLEAR : Weather.Type.BLIZZARD, 999f, 300f);
            Log.info("Benchmark: faza " + (phase + 1) + "/3 (" + (phase == 0 ? "czyste niebo" : phase == 1 ? "zamiec" : "zamiec + lawina") + ")");
        }

        float ang = benchT * 0.10f;
        float rad = 110f + 30f * (float) Math.sin(benchT * 0.2f);
        float cx = s.baseX + (float) Math.cos(ang) * rad, cz = s.baseZ + (float) Math.sin(ang) * rad;
        float cy = s.world.groundHeight(cx, cz) + 14f;
        float yaw = (float) Math.toDegrees(Math.atan2(s.baseX - cx, -(s.baseZ - cz))) + 40f * (float) Math.sin(benchT * 0.4f);
        camera.setAngles(yaw, -4f + 6f * (float) Math.sin(benchT * 0.25f));
        camera.setPosition(cx, cy, cz);

        s.world.update(cx, cz);
        w.setExposure(1f);
        w.update(dt, WorldGenerator.altitudeMeters(cy));
        if (phase == 2 && !benchAvalancheDone) {
            benchAvalancheDone = avalanches.forceSpawn(s.world, cx, s.world.groundHeight(cx, cz), cz);
        }
        avalanches.update(dt, s.world, w, particles, cx, s.world.groundHeight(cx, cz), cz, false);
        particles.update(dt, cx, cy, cz, w, s.world);
        fx.update(dt, camera, s.player, s.vitals, w, settings);

        if (benchT > 4f) {                                   // pierwsze 4 s: rozgrzewka (generowanie chunkow)
            benchStats[phase].add(rawDt);
            if ((frameCounter & 63) == 0) {
                benchVerts[phase] = Math.max(benchVerts[phase], renderer.getVertexTotal());
                benchParticles[phase] = Math.max(benchParticles[phase], particles.activeCount());
                benchChunks[phase] = Math.max(benchChunks[phase], renderer.getDrawnChunks());
            }
        }
        if (benchT >= 3f * BENCH_PHASE_S) finishBenchmark();
    }

    private void finishBenchmark() {
        String[] names = {"czyste niebo", "zamiec", "zamiec + lawina"};
        StringBuilder sb = new StringBuilder();
        sb.append("SUMMIT: Beyond Limits ").append(Version.GAME).append(" - benchmark\n");
        sb.append("GPU: ").append(dbg.gpu).append("\n");
        sb.append("Rozdzielczosc: ").append(width).append("x").append(height)
          .append(", preset: ").append(settings.presetName())
          .append(", zasieg ").append(settings.viewDistance).append(" chunkow")
          .append(", czastki ").append(Math.round(settings.particleDensity * 100f)).append("%")
          .append(", detal lodu ").append(Math.round(settings.iceDetail * 100f)).append("%")
          .append(", animacja wiatru ").append(settings.windAnimation).append("\n");
        sb.append("Java ").append(System.getProperty("java.version")).append(", ").append(System.getProperty("os.name")).append("\n\n");
        float worstLow = Float.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            benchStats[i].snapshot();
            float low = benchStats[i].lowFps();
            worstLow = Math.min(worstLow, low);
            sb.append(String.format("Faza %d (%s): sr. %.0f FPS, 1%% low %.0f FPS, najgorsza klatka %.1f ms, klatek %d, wierzch. %.2f M, chunkow rysowanych %d, czastek %d%n",
                    i + 1, names[i], benchStats[i].avgFps(), low, benchStats[i].maxMs, benchStats[i].count(),
                    benchVerts[i] / 1e6, benchChunks[i], benchParticles[i]));
        }
        String verdict = worstLow >= 60f ? "plynnie (1% low >= 60 FPS)" : worstLow >= 30f ? "granicznie (1% low 30-60 FPS) - zmniejsz preset" : "za wolno (1% low < 30 FPS) - uzyj presetu Niska";
        sb.append("\nOcena: ").append(verdict).append("\n");
        for (String line : sb.toString().split("\n")) Log.info(line);
        try {
            java.nio.file.Files.createDirectories(java.nio.file.Paths.get("logs"));
            java.nio.file.Files.writeString(java.nio.file.Paths.get("logs", "benchmark.txt"), sb.toString());
            Log.info("Wyniki zapisano w logs/benchmark.txt");
        } catch (java.io.IOException e) {
            Log.error("Nie mozna zapisac benchmark.txt", e);
        }
        glfwSetWindowShouldClose(window, true);
    }

    // ============================================================ opcje

    private void applySettings() {
        camera.setBaseFov(settings.fov);
        renderer.setQuality(settings.windAnimation, settings.iceDetail);
        particles.setDensity(settings.particleDensity);
        glfwSwapInterval(settings.vsync ? 1 : 0);
        if (menuWorld != null) menuWorld.setLoadRadius(settings.viewDistance);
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
        Log.info("Zamykanie gry.");
        settings.save();
        if (soundManager != null) soundManager.close();
        if (loader != null) loader.cancel();
        ItemIcons.dispose();
        UiAssets.dispose();
        if (assets != null) assets.dispose();
        ui.dispose();
        particles.dispose();
        renderer.dispose();
        glfwDestroyWindow(window);
        glfwTerminate();
    }
}
