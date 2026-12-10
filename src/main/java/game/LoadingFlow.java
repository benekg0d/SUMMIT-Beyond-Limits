package game;

import java.util.List;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/**
 * Intro i ekrany ladowania (0.3.4 - wydzielone z {@link Game}): plan ladowania po starcie (shadery, efekty,
 * tekstury, dzwieki, teren menu, siatki) oraz ladowanie swiata dla nowej gry / wczytania zapisu. Praca CPU w watku
 * tla ({@link Loader}), OpenGL w malych krokach na watku renderujacym.
 */
final class LoadingFlow {

    /** Reakcje {@link Game} na koniec etapow. */
    interface Host {
        /** Ladowanie startowe zakonczone - pokaz menu. */
        void bootFinished();
        /** Swiat gotowy (nowa gra albo wczytany zapis). */
        void sessionLoaded(Session s, boolean isNew);
        /** Blad ladowania, gracz nacisnal Esc. {@code boot} = blad przy starcie gry (wtedy zamykamy). */
        void loadAborted(boolean boot, String message);
    }

    static final String INTRO_AMBIENT = "ambient/mountain_wind.mp3";
    static final String[] PRELOAD_SOUNDS = {
        "ambient/mountain_wind.mp3", "ambient/winter_wind.mp3", "ambient/blizzard_ambience.mp3", "ambient/snow_fall.mp3",
        "ambient/ice_shattering.mp3", "player/fast_breathing.mp3", "player/panicked_breathing.mp3",
        "player/footstep1.mp3", "player/footstep2.mp3", "player/footstep3.mp3", "player/footstep4.mp3", "player/footstep5.mp3"
    };

    private final GameWindow window;
    private final Settings settings;
    private final Assets assets;
    private final Renderer renderer;
    private final ParticleSystem particles;
    private final SoundManager sound;
    private final MenuScene menuScene;
    private final LoadingScreen screen;
    private final Backdrop backdrop;
    private final Host host;

    private Loader loader;
    private Intro intro;
    private Runnable afterLoad;
    private boolean bootLoading, introAmbient;
    private float ambientGain;

    LoadingFlow(GameWindow window, Settings settings, Assets assets, Backdrop backdrop, Renderer renderer, ParticleSystem particles,
                SoundManager sound, MenuScene menuScene, Host host) {
        this.window = window;
        this.settings = settings;
        this.assets = assets;
        this.backdrop = backdrop;
        this.renderer = renderer;
        this.particles = particles;
        this.sound = sound;
        this.menuScene = menuScene;
        this.host = host;
        this.screen = new LoadingScreen(assets, backdrop);
    }

    boolean introActive() { return intro != null; }

    void startIntro() { intro = new Intro(assets, backdrop); }

    /** Synchroniczna inicjalizacja silnika - tylko dla --benchmark (bez ekranow startowych). */
    void initEngineBlocking() {
        renderer.init(window.width, window.height);
        particles.init();
        renderer.setQuality(settings.windAnimation, settings.iceDetail);
        particles.setDensity(settings.particleDensity);
        assets.startDecoding();
        menuScene.create(settings, null);
        List<Renderer.Prepared> prep = Renderer.prepareMeshes(menuScene.world, menuScene.x, menuScene.z, null);
        renderer.adoptPrepared(prep, new int[]{0}, Long.MAX_VALUE);
    }

    /** Plan ladowania po starcie: shadery -> efekty -> tekstury -> dzwiek -> teren menu -> siatki -> koniec. */
    @SuppressWarnings("unchecked")
    void beginBoot(boolean fromBlack) {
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
                renderer.initPost(window.width, window.height);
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
                sound.preload(PRELOAD_SOUNDS[i]);
                t.progress((i + 1f) / PRELOAD_SOUNDS.length);
                t.detail((i + 1) + " / " + PRELOAD_SOUNDS.length);
            }
        });
        loader.addWorker("terrain", "loading.terrain", 4f, t -> menuScene.create(settings, t));
        loader.addWorker("meshes", "loading.meshes", 7f, t -> prep[0] = Renderer.prepareMeshes(menuScene.world, menuScene.x, menuScene.z, t));
        loader.addGl("upload", "loading.upload", 2f, t -> {
            boolean done = renderer.adoptPrepared(prep[0], cursor, 6_000_000L);
            t.progress(prep[0].isEmpty() ? 1f : (float) cursor[0] / prep[0].size());
            return done;
        });
        loader.addGl("finalize", "loading.finalize", 1f, t -> {
            sound.updateAmbient(menuScene.weather);
            return true;
        });
        bootLoading = true;
        afterLoad = host::bootFinished;
        screen.start(loader, "loading.title", fromBlack);
    }

    /** Ladowanie swiata. slotArg: id zapisu (wczytanie) albo sciezka slot1.properties (import 0.3.1, gdy legacy). */
    @SuppressWarnings("unchecked")
    void beginSession(final boolean isNew, final long seed, final String slotArg, final boolean legacy) {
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
        afterLoad = () -> host.sessionLoaded(box[0], isNew);
        screen.start(loader, isNew ? "loading.title.new" : "loading.title.load", true);
    }

    void updateIntro(float dt, Input input) {
        assets.pump();
        intro.update(dt, input);
        if (!introAmbient && sound.isLoaded(INTRO_AMBIENT)) {
            sound.setAmbientGain(0f);
            sound.startAmbient(INTRO_AMBIENT);
            introAmbient = true;
        }
        if (introAmbient) {
            ambientGain = intro.audioGain();
            sound.setAmbientGain(ambientGain);
        }
        if (intro.isFinished()) {
            boolean skipped = intro.wasSkipped();
            intro = null;
            beginBoot(skipped);
        }
    }

    void updateLoading(float dt, Input input) {
        assets.pump();
        loader.update(8_000_000L);
        screen.update(dt);
        if (introAmbient && ambientGain < 1f) {
            ambientGain = Math.min(1f, ambientGain + dt / 1.4f);
            sound.setAmbientGain(ambientGain);
        }
        if (screen.failed()) {
            if (input.wasPressed(GLFW_KEY_ESCAPE)) host.loadAborted(bootLoading, loader.errorMessage());
            return;
        }
        if (screen.readyToLeave() && afterLoad != null) {
            Runnable r = afterLoad;
            afterLoad = null;
            r.run();
        }
    }

    /** Czarne tlo + intro albo ekran ladowania. */
    void render(Ui ui) {
        glClearColor(0f, 0f, 0f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        ui.begin(window.width, window.height, 1f);
        if (intro != null) intro.draw(ui);
        else screen.draw(ui);
        ui.end();
    }

    void cancel() { if (loader != null) loader.cancel(); }
}
