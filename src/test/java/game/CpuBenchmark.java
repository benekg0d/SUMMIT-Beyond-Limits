package game;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pomiar wydajnosci CZESCI CPU gry bez okna i bez GPU (0.3.4): generowanie swiata (nowa gra), budowa siatek chunkow
 * (to, co ekran ladowania robi w watku tla), symulacja klatki rozgrywki (gracz, parametry, pogoda, czastki, lawiny)
 * i przygotowanie modelu postaci. Wynik: mediana i najgorszy z kilku powtorzen.
 * <p>NIE mierzy renderowania (GPU) - do tego jest {@code --benchmark} w grze. Uruchomienie: {@code gradlew cpuBenchmark}.
 */
public class CpuBenchmark {

    static float[] run(int n, Runnable r) {
        float[] ms = new float[n];
        for (int i = 0; i < n; i++) {
            long t0 = System.nanoTime();
            r.run();
            ms[i] = (System.nanoTime() - t0) / 1e6f;
        }
        Arrays.sort(ms);
        return ms;
    }

    static String fmt(String name, float[] ms, String unit) {
        return String.format(Locale.ROOT, "%-46s mediana %8.2f %s   min %8.2f   max %8.2f   (n=%d)", name, ms[ms.length / 2], unit, ms[0], ms[ms.length - 1], ms.length);
    }

    public static void main(String[] a) {
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 42L;
        int reps = a.length > 1 ? Integer.parseInt(a[1]) : 3;
        Settings st = new Settings();
        StringBuilder out = new StringBuilder();
        out.append("SUMMIT ").append(Version.GAME).append(" - pomiar CPU (bez GPU), seed ").append(seed).append('\n');
        out.append("CPU: ").append(Runtime.getRuntime().availableProcessors()).append(" watkow, ").append(System.getProperty("os.arch"))
           .append(", Java ").append(System.getProperty("java.version")).append(", max heap ").append(Runtime.getRuntime().maxMemory() >> 20).append(" MB\n");
        out.append("Zasieg widzenia: ").append(st.viewDistance).append(" chunkow\n\n");

        // 1) nowa gra: generowanie regionu i terenu wokol Lukli (watek tla ekranu ladowania)
        Session[] box = new Session[1];
        run(1, () -> box[0] = new Session(seed, st, Float.NaN, Float.NaN));            // rozgrzewka JIT
        float[] gen = run(reps, () -> box[0] = new Session(seed, st, Float.NaN, Float.NaN));
        out.append(fmt("Nowa gra (Session: region + teren)", gen, "ms")).append('\n');

        // 2) siatki wszystkich wczytanych chunkow (pierwsze wejscie do swiata)
        Session s = box[0];
        int[] chunks = new int[1];
        long[] verts = new long[1];
        float[] mesh = run(reps, () -> {
            s.world.markAllDirty();
            List<Renderer.Prepared> p = Renderer.prepareMeshes(s.world, s.player.getX(), s.player.getZ(), null);
            chunks[0] = p.size();
        });
        out.append(fmt("Siatki chunkow startowych (" + chunks[0] + " chunkow)", mesh, "ms")).append('\n');
        out.append(String.format(Locale.ROOT, "%-46s %8.2f ms%n", "  sredni czas siatki 1 chunka", mesh[mesh.length / 2] / Math.max(1, chunks[0])));

        // 3) klatka rozgrywki: gracz idzie po szlaku w zamieci, z czastkami i lawina w tle
        Input in = new Input(1L);
        in.setSimulated(org.lwjgl.glfw.GLFW.GLFW_KEY_W, true);
        Camera cam = new Camera();
        Weather w = s.weather;
        w.load(Weather.Type.BLIZZARD, 9999f, 300f);
        ParticleSystem ps = new ParticleSystem();
        ps.setDensity(st.particleDensity);
        AvalancheSystem av = new AvalancheSystem(seed);
        PlayerModel model = new PlayerModel();
        float dt = 1f / 60f;
        Runnable frame = () -> {
            Player p = s.player;
            p.update(dt, in, cam, s.world, w, s.vitals);
            s.exp.update(dt, s, w);
            s.vitals.update(dt, p.getAltitudeMeters(), p.getActivity(), p.getSlopeTan(), w, s.isSheltered());
            w.update(dt, p.getAltitudeMeters());
            s.world.update(p.getX(), p.getZ());
            cam.setPosition(p.getX(), p.getEyeY(), p.getZ());
            av.update(dt, s.world, w, ps, p.getX(), p.getY(), p.getZ(), false);
            ps.update(dt, cam.getX(), cam.getY(), cam.getZ(), w, s.world);
            model.update(dt, p, cam, s.exp);
            while (s.exp.consumeMessage() != null) { }
            while (p.consumeNotice() != null) { }
        };
        for (int i = 0; i < 600; i++) frame.run();                                          // rozgrzewka
        av.forceSpawn(s.world, s.player.getX(), s.player.getY(), s.player.getZ());
        float[] frames = run(3600, frame);
        out.append(fmt("Klatka symulacji (zamiec, czastki, lawina)", frames, "ms")).append('\n');
        float p99 = frames[(int) (frames.length * 0.99f)];
        out.append(String.format(Locale.ROOT, "%-46s %8.2f ms  -> limit CPU ok. %.0f FPS (bez renderowania)%n", "  99. percentyl klatki", p99, 1000f / Math.max(0.01f, p99)));
        out.append(String.format(Locale.ROOT, "%-46s %8d%n", "  aktywne czastki na koniec", ps.activeCount()));

        System.out.print(out);
        try {
            java.nio.file.Path f = game.util.GameDirs.logs().resolve("cpu_benchmark.txt");
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.writeString(f, out.toString());
            System.out.println("\nZapisano: " + f);
        } catch (java.io.IOException e) {
            System.out.println("Nie mozna zapisac wyniku: " + e.getMessage());
        }
    }
}
