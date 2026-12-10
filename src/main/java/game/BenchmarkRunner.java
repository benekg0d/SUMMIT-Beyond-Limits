package game;

import game.util.GameDirs;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Automatyczny test wydajnosci ({@code --benchmark}, 0.3.4 - wydzielony z {@link Game}): 3 fazy po 20 s (czyste
 * niebo, zamiec, zamiec + lawina), kamera lata po stalej trasie nad Lukla (seed 8848), ustawienia jakosci jak
 * w opcjach, VSync wylaczony. Pierwsze 4 s - rozgrzewka (generowanie chunkow), bez pomiaru.
 * <p>Wyniki w katalogu danych gry ({@code logs/}): {@code benchmark.txt} (podsumowanie, nadpisywane),
 * {@code benchmark_RRRRMMDD_GGMMSS.txt} i {@code .csv} (czasy wszystkich klatek: faza, ms) - do porownan miedzy
 * komputerami i wersjami. Uruchomienie: {@code gradlew run --args="--benchmark"} albo {@code scripts/BENCHMARK.bat}.
 */
final class BenchmarkRunner {
    static final float PHASE_S = 20f, WARMUP_S = 4f;
    static final String[] PHASES = {"czyste niebo", "zamiec", "zamiec + lawina"};

    private float t;
    private int phase = -1;
    private boolean avalancheDone;
    private final PerfStats[] stats = {new PerfStats(60000), new PerfStats(60000), new PerfStats(60000)};
    private final long[] verts = new long[3];
    private final int[] particles = new int[3], chunks = new int[3];
    private final StringBuilder csv = new StringBuilder(256 * 1024).append("phase,time_s,frame_ms\n");
    private int frames;

    /** Zwraca true, gdy benchmark sie zakonczyl (wyniki zapisane). */
    boolean update(float dt, float rawDt, Session s, Camera camera, PlayController play, ParticleSystem ps, Renderer renderer, Settings settings) {
        Weather w = s.weather;
        t += dt;
        int ph = Math.min(2, (int) (t / PHASE_S));
        if (ph != phase) {
            phase = ph;
            w.load(ph == 0 ? Weather.Type.CLEAR : Weather.Type.BLIZZARD, 999f, 300f);
            Log.info("Benchmark: faza " + (ph + 1) + "/3 (" + PHASES[ph] + ")");
        }

        float ang = t * 0.10f;
        float rad = 110f + 30f * (float) Math.sin(t * 0.2f);
        float cx = s.baseX + (float) Math.cos(ang) * rad, cz = s.baseZ + (float) Math.sin(ang) * rad;
        float cy = s.world.groundHeight(cx, cz) + 14f;
        float yaw = (float) Math.toDegrees(Math.atan2(s.baseX - cx, -(s.baseZ - cz))) + 40f * (float) Math.sin(t * 0.4f);
        camera.setAngles(yaw, -4f + 6f * (float) Math.sin(t * 0.25f));
        camera.setPosition(cx, cy, cz);

        s.world.update(cx, cz);
        w.setExposure(1f);
        w.update(dt, WorldGenerator.altitudeMeters(cy));
        AvalancheSystem av = play.avalanches();
        if (ph == 2 && !avalancheDone) avalancheDone = av.forceSpawn(s.world, cx, s.world.groundHeight(cx, cz), cz);
        av.update(dt, s.world, w, ps, cx, s.world.groundHeight(cx, cz), cz, false);
        ps.update(dt, cx, cy, cz, w, s.world);
        play.fx.update(dt, camera, s.player, s.vitals, w, settings);

        if (t > WARMUP_S) {
            stats[ph].add(rawDt);
            frames++;
            if (frames < 200_000) csv.append(ph + 1).append(',').append(String.format(java.util.Locale.ROOT, "%.3f,%.3f", t, rawDt * 1000f)).append('\n');
            if ((frames & 63) == 0) {
                verts[ph] = Math.max(verts[ph], renderer.getVertexTotal());
                particles[ph] = Math.max(particles[ph], ps.activeCount());
                chunks[ph] = Math.max(chunks[ph], renderer.getDrawnChunks());
            }
        }
        return t >= 3f * PHASE_S;
    }

    /** Raport tekstowy; zapisuje pliki do katalogu logs/ danych gry. */
    String finish(String gpu, int width, int height, Settings settings) {
        StringBuilder sb = new StringBuilder();
        sb.append("SUMMIT: Beyond Limits ").append(Version.GAME).append(" - benchmark\n");
        sb.append("Data: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\n");
        sb.append("GPU: ").append(gpu).append("\n");
        sb.append("CPU: ").append(Runtime.getRuntime().availableProcessors()).append(" watkow, ")
          .append(System.getProperty("os.arch")).append(", RAM dla Javy (max) ").append(Runtime.getRuntime().maxMemory() / (1024 * 1024)).append(" MB\n");
        sb.append("Rozdzielczosc: ").append(width).append("x").append(height)
          .append(", preset: ").append(settings.presetName())
          .append(", zasieg ").append(settings.viewDistance).append(" chunkow")
          .append(", czastki ").append(Math.round(settings.particleDensity * 100f)).append("%")
          .append(", detal lodu ").append(Math.round(settings.iceDetail * 100f)).append("%")
          .append(", animacja wiatru ").append(settings.windAnimation).append("\n");
        sb.append("Java ").append(System.getProperty("java.version")).append(", ").append(System.getProperty("os.name")).append("\n\n");
        float worstLow = Float.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            stats[i].snapshot();
            float low = stats[i].lowFps();
            worstLow = Math.min(worstLow, low);
            sb.append(String.format(java.util.Locale.ROOT, "Faza %d (%s): sr. %.0f FPS, 1%% low %.0f FPS, najgorsza klatka %.1f ms, klatek %d, wierzch. %.2f M, chunkow rysowanych %d, czastek %d%n",
                    i + 1, PHASES[i], stats[i].avgFps(), low, stats[i].maxMs, stats[i].count(),
                    verts[i] / 1e6, chunks[i], particles[i]));
        }
        sb.append("\nOcena: ").append(verdict(worstLow)).append("\n");
        for (String line : sb.toString().split("\n")) Log.info(line);
        try {
            Path dir = GameDirs.logs();
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            Files.writeString(dir.resolve("benchmark.txt"), sb.toString(), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("benchmark_" + stamp + ".txt"), sb.toString(), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("benchmark_" + stamp + ".csv"), csv.toString(), StandardCharsets.UTF_8);
            Log.info("Wyniki zapisano w " + dir.resolve("benchmark.txt") + " (+ benchmark_" + stamp + ".csv)");
        } catch (IOException e) {
            Log.error("Nie mozna zapisac wynikow benchmarku", e);
        }
        return sb.toString();
    }

    static String verdict(float worstLow) {
        return worstLow >= 60f ? "plynnie (1% low >= 60 FPS)"
                : worstLow >= 30f ? "granicznie (1% low 30-60 FPS) - zmniejsz preset"
                : "za wolno (1% low < 30 FPS) - uzyj presetu Niska";
    }
}
