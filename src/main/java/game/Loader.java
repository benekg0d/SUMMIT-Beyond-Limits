package game;

import java.util.ArrayList;
import java.util.List;

/**
 * Sekwencyjny, mierzalny system ladowania zasobow (0.2.4). Kazda faza to prawdziwa praca:
 *  - faza "worker" (CPU: generowanie terenu, budowa siatek, dekodowanie dzwiekow) dziala w watku tla,
 *  - faza "GL" (kompilacja shaderow, wysylanie siatek/tekstur do GPU) dziala w watku renderujacym, w malych
 *    krokach (tick) z budzetem czasu na klatke, wiec okno stale sie odrysowuje i reaguje na zdarzenia.
 * Postep ogolny = suma wag ukonczonych faz + waga biezacej * jej raportowany postep. Zadnego sztucznego "ladowania".
 */
public final class Loader {

    public interface WorkerJob { void run(Task t) throws Exception; }

    public interface GlJob { boolean tick(Task t) throws Exception; }

    /** Uchwyt fazy - pozwala zadaniu zglaszac postep, aktualna etykiete i szczegoly. */
    public static final class Task {
        private volatile String labelKey;
        private volatile String detail = "";
        private volatile float progress;
        private volatile boolean done;
        private volatile boolean cancelled;
        final float weight;
        final String name;
        final WorkerJob worker;
        final GlJob gl;
        boolean started;
        long startNanos;

        Task(String name, String labelKey, float weight, WorkerJob worker, GlJob gl) {
            this.name = name;
            this.labelKey = labelKey;
            this.weight = weight;
            this.worker = worker;
            this.gl = gl;
        }

        public void progress(float f) { progress = Math.max(0f, Math.min(1f, f)); }
        public void label(String key) { labelKey = key; }
        public void detail(String d) { detail = d == null ? "" : d; }
        public boolean cancelled() { return cancelled; }
    }

    private final List<Task> tasks = new ArrayList<>();
    private int current;
    private float totalWeight;
    private volatile Throwable error;
    private volatile String errorTask = "";
    private volatile boolean cancelled;
    private long startNanos;
    private boolean logged;

    public Loader addWorker(String name, String labelKey, float weight, WorkerJob job) {
        tasks.add(new Task(name, labelKey, weight, job, null));
        totalWeight += weight;
        return this;
    }

    public Loader addGl(String name, String labelKey, float weight, GlJob job) {
        tasks.add(new Task(name, labelKey, weight, null, job));
        totalWeight += weight;
        return this;
    }

    /** Wywolywac co klatke w watku renderujacym. budgetNanos = ile czasu wolno poswiecic na kroki GL. */
    public void update(long budgetNanos) {
        if (error != null || isFinished()) return;
        if (startNanos == 0) startNanos = System.nanoTime();
        long deadline = System.nanoTime() + budgetNanos;
        while (current < tasks.size() && error == null) {
            Task t = tasks.get(current);
            if (!t.started) {
                t.started = true;
                t.startNanos = System.nanoTime();
                if (t.worker != null) startWorker(t);
            }
            if (t.worker != null) {
                if (!t.done) return;                       // czekamy na watek tla (UI rysuje sie dalej)
            } else if (!t.done) {
                try {
                    if (t.gl.tick(t)) t.done = true;
                } catch (Throwable e) {
                    fail(t, e);
                    return;
                }
            }
            if (t.done) {
                t.progress = 1f;
                Log.info(String.format("Ladowanie [%s]: %.0f ms", t.name, (System.nanoTime() - t.startNanos) / 1e6));
                current++;
                if (System.nanoTime() >= deadline) return;  // oddajemy klatke - pasek postepu musi sie odswiezyc
            } else {
                return;                                     // faza GL wymaga kolejnych klatek
            }
        }
        if (isFinished() && !logged) {
            logged = true;
            Log.info(String.format("Ladowanie zakonczone w %.0f ms", (System.nanoTime() - startNanos) / 1e6));
        }
    }

    private void startWorker(Task t) {
        Thread th = new Thread(() -> {
            try {
                t.worker.run(t);
                t.done = true;
            } catch (Throwable e) {
                fail(t, e);
            }
        }, "loader-" + t.name);
        th.setDaemon(true);
        th.start();
    }

    private void fail(Task t, Throwable e) {
        errorTask = t.name;
        error = e;
        Log.error("Blad ladowania w fazie '" + t.name + "'", e);
    }

    /** Przerywa prace (okno zamykane w trakcie ladowania). */
    public void cancel() {
        cancelled = true;
        for (Task t : tasks) t.cancelled = true;
    }

    public boolean isCancelled() { return cancelled; }

    public boolean isFinished() { return current >= tasks.size(); }

    public boolean hasFailed() { return error != null; }

    public String errorMessage() {
        Throwable e = error;
        if (e == null) return "";
        String m = e.getMessage();
        return errorTask + ": " + (m != null ? m : e.getClass().getSimpleName());
    }

    /** Rzeczywisty postep 0..1. */
    public float progress() {
        if (totalWeight <= 0f) return 1f;
        float done = 0f;
        for (int i = 0; i < tasks.size(); i++) {
            Task t = tasks.get(i);
            if (i < current) done += t.weight;
            else if (i == current) done += t.weight * t.progress;
        }
        return Math.min(1f, done / totalWeight);
    }

    public String labelKey() {
        if (current >= tasks.size()) return tasks.isEmpty() ? "" : tasks.get(tasks.size() - 1).labelKey;
        return tasks.get(current).labelKey;
    }

    public String detail() {
        return current >= tasks.size() ? "" : tasks.get(current).detail;
    }
}
