package game;

import game.resources.ResourceManager;
import game.util.ResourceId;

import javax.sound.sampled.*;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Dodatkowy system audio dla SUMMIT: Beyond Limits.
 * Dekodowanie MP3 zapewnia MP3SPI dodane jako zaleznosc Gradle.
 * <p>0.3.4: pliki przez {@link ResourceManager} ({@code summit:sounds/...}) - paczka zasobow moze podmienic dzwiek
 * (MP3 albo WAV pod ta sama nazwa). Plik z paczki, ktory sie nie dekoduje albo jest za dlugi, jest odrzucany
 * z wpisem w diagnostyce i zastapiony dzwiekiem gry.
 */
public final class SoundManager implements AutoCloseable {

    private final Map<String, Clip> clips = new HashMap<>();
    private final Random random = new Random();
    private String currentAmbient;
    private String currentBreathing;
    private float footstepTimer;
    private float iceTimer = 18f;
    private float masterVolume = 0.78f;
    private float ambientGain = 1f;          // dodatkowe wyciszenie/narastanie ambientu (intro, ladowanie)
    private boolean closed;

    /** Limit zdekodowanego dzwieku (PCM) z paczki zasobow/moda - ochrona przed "bomba dekompresyjna". */
    public static final long MAX_PCM_BYTES = 64L * 1024 * 1024;

    /** Identyfikator zasobu dzwieku: "ambient/x.mp3" -> summit:sounds/ambient/x.mp3. */
    public static ResourceId soundId(String path) {
        return ResourceId.of("summit", "sounds/" + path);
    }

    /** Zdekodowany dzwiek (PCM 16 bit) - bez urzadzenia audio, testowalne. */
    public static final class Pcm {
        public final AudioFormat format;
        /** Probki PCM; wazne sa pierwsze {@link #length} bajtow (bufor moze byc wiekszy - bez kopiowania). */
        public final byte[] data;
        public final int length;
        Pcm(AudioFormat f, byte[] d, int len) { format = f; data = d; length = len; }
        public float seconds() { return length / (float) format.getFrameSize() / format.getFrameRate(); }
    }

    /** Dekoduje MP3/WAV z bajtow do PCM 16 bit. {@code maxPcm} &lt;= 0 = bez limitu. Rzuca wyjatek z opisem przy bledzie. */
    public static Pcm decode(byte[] bytes, long maxPcm) throws Exception {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("pusty plik");
        try (AudioInputStream encoded = AudioSystem.getAudioInputStream(new java.io.BufferedInputStream(new java.io.ByteArrayInputStream(bytes)))) {
            AudioFormat source = encoded.getFormat();
            AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, source.getSampleRate(), 16,
                    source.getChannels(), source.getChannels() * 2, source.getSampleRate(), false);
            try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm, encoded)) {
                // bufor od razu w przyblizonym rozmiarze (MP3 ok. 6-7x mniejszy niz PCM), bez kopii na koncu -
                // dlugie nagrania (np. zamiec ~130 MB PCM) nie potrajaja zuzycia pamieci przy dekodowaniu
                long guess = Math.max(1 << 16, Math.min((long) bytes.length * 7L, 256L << 20));
                if (maxPcm > 0) guess = Math.min(guess, maxPcm + (1 << 16));
                byte[] buf = new byte[(int) guess];
                int len = 0, n;
                while (true) {
                    if (buf.length - len < (1 << 15)) {            // read() czyta tylko cale ramki - zawsze zostaw zapas
                        long grow = Math.min((long) buf.length * 3 / 2 + (1 << 16), Integer.MAX_VALUE - 16);
                        if (grow <= buf.length) throw new IllegalArgumentException("dzwiek za dlugi");
                        buf = java.util.Arrays.copyOf(buf, (int) grow);
                    }
                    n = decoded.read(buf, len, buf.length - len);
                    if (n <= 0) break;
                    len += n;
                    if (maxPcm > 0 && len > maxPcm) throw new IllegalArgumentException("po zdekodowaniu ponad " + (maxPcm >> 20) + " MB PCM (za dlugi)");
                }
                if (len == 0) throw new IllegalArgumentException("brak probek audio");
                return new Pcm(pcm, buf, len);
            }
        }
    }

    /**
     * Wybiera plik dzwieku wg priorytetow ResourceManager i dekoduje go. Plik z paczki/moda, ktory sie nie dekoduje
     * albo przekracza {@link #MAX_PCM_BYTES}, jest odrzucany (wpis w diagnostyce) i zastepowany dzwiekiem gry.
     * {@code srcOut[0]} = zrodlo ("pack:..", "base"...). Null, gdy brak dzwieku. Bez urzadzenia audio - testowalne.
     */
    public static Pcm resolve(String path, String[] srcOut) {
        ResourceId id = soundId(path);
        if (id == null) { Log.warn("[Audio] Niepoprawna sciezka dzwieku: " + path); return null; }
        String[] src = new String[1];
        byte[] bytes = ResourceManager.load(id, src);
        if ((bytes == null || "base".equals(src[0])) && path.endsWith(".mp3")) {
            // paczka moze dostarczyc WAV pod ta sama nazwa (np. sounds/ambient/snow_fall.wav zamiast .mp3)
            ResourceId wav = soundId(path.substring(0, path.length() - 4) + ".wav");
            String[] wsrc = new String[1];
            byte[] w = wav == null ? null : ResourceManager.load(wav, wsrc);
            if (w != null && !"base".equals(wsrc[0])) { bytes = w; src[0] = wsrc[0]; id = wav; }
        }
        if (bytes == null) return null;
        if (!"base".equals(src[0])) {
            try {
                Pcm p = decode(bytes, MAX_PCM_BYTES);
                if (srcOut != null) srcOut[0] = src[0];
                return p;
            } catch (Exception e) {
                ResourceManager.report("Dzwiek " + id + " (" + src[0] + ") odrzucony: " + e.getMessage() + " - uzyto dzwieku gry");
                id = soundId(path);
                bytes = ResourceManager.loadBase(id);
                if (bytes == null) return null;
            }
        }
        try {
            Pcm p = decode(bytes, 0);
            if (srcOut != null) srcOut[0] = "base";
            return p;
        } catch (Exception e) {
            Log.warn("[Audio] Nie mozna zdekodowac " + id + ": " + e.getMessage());
            return null;
        }
    }

    private Clip load(String path) {
        if (closed) return null;
        Pcm pcm = resolve(path, null);
        if (pcm == null) {
            if (!path.equals("ambient/avalanche.mp3")) Log.warn("[Audio] Brak dzwieku: " + path);
            return null;
        }
        try {
            Clip clip = AudioSystem.getClip();
            clip.open(pcm.format, pcm.data, 0, pcm.length);
            applyVolume(clip, path);
            return clip;
        } catch (Exception e) {
            Log.warn("[Audio] Nie mozna otworzyc klipu " + path + ": " + e.getMessage());
            return null;
        }
    }

    private int resourceGeneration = ResourceManager.generation();

    /**
     * Wywolywac raz na klatke (watek gry): po zmianie paczek zasobow/modow zwalnia zdekodowane klipy i wznawia
     * biezacy ambient i oddech - juz z nowych plikow (0.3.4).
     */
    public void syncResources() {
        int g = ResourceManager.generation();
        if (g == resourceGeneration || closed) return;
        resourceGeneration = g;
        String amb = currentAmbient, breath = currentBreathing;
        synchronized (clips) {
            for (Clip c : clips.values()) if (c != null) { c.stop(); c.close(); }
            clips.clear();
        }
        currentAmbient = null;
        currentBreathing = null;
        if (amb != null) startAmbient(amb);
        if (breath != null) { currentBreathing = breath; loop(breath); }
        Log.info("[Audio] Zasoby zmienione - dzwieki wczytane ponownie");
    }

    /**
     * Zwraca klip, dekodujac go przy pierwszym uzyciu. Dekodowanie (wolne) odbywa sie poza blokada, wiec
     * {@link #preload} moze dzialac w watku tla, gdy watek renderujacy odpytuje {@link #isLoaded}.
     */
    private Clip clip(String path) {
        synchronized (clips) {
            if (clips.containsKey(path)) return clips.get(path);
        }
        int gen = ResourceManager.generation();
        Clip c = load(path);
        synchronized (clips) {
            if (gen != ResourceManager.generation()) {   // w trakcie dekodowania zmieniono paczki - klip nieaktualny
                if (c != null) c.close();
                return null;
            }
            if (clips.containsKey(path)) {          // ktos byl szybszy
                if (c != null) c.close();
                return clips.get(path);
            }
            clips.put(path, c);
        }
        return c;
    }

    /** Dekoduje klip z wyprzedzeniem (ladowanie zasobow, watek tla). */
    public boolean preload(String path) {
        return clip(path) != null;
    }

    public boolean isLoaded(String path) {
        synchronized (clips) {
            return clips.get(path) != null;
        }
    }

    /** Ustawia konkretny ambient (np. wiatr w intro); pozniej przejmuje go updateAmbient(). */
    public void startAmbient(String path) {
        if (path.equals(currentAmbient)) return;
        if (currentAmbient != null) stop(currentAmbient);
        currentAmbient = path;
        loop(path);
    }

    /** Mnoznik glosnosci ambientu 0..1 (plynne wejscie w intro, wyciszenie przy pominieciu). */
    public void setAmbientGain(float gain) {
        float g = Math.max(0f, Math.min(1f, gain));
        if (Math.abs(g - ambientGain) < 0.01f) return;
        ambientGain = g;
        synchronized (clips) {
            for (Map.Entry<String, Clip> e : clips.entrySet()) {
                if (e.getValue() != null && e.getKey().startsWith("ambient/")) applyVolume(e.getValue(), e.getKey());
            }
        }
    }

    public void play(String path) {
        Clip c = clip(path);
        if (c == null) return;
        if (c.isRunning()) c.stop();
        c.setFramePosition(0);
        c.start();
    }

    public void loop(String path) {
        Clip c = clip(path);
        if (c == null || c.isRunning()) return;
        c.setFramePosition(0);
        c.loop(Clip.LOOP_CONTINUOUSLY);
    }

    public void stop(String path) {
        Clip c;
        synchronized (clips) {
            c = clips.get(path);
        }
        if (c != null && c.isRunning()) {
            c.stop();
            c.setFramePosition(0);
        }
    }

    public void setMasterVolume(float volume) {
        masterVolume = Math.max(0f, Math.min(1f, volume));
        synchronized (clips) {
            for (Map.Entry<String, Clip> e : clips.entrySet()) if (e.getValue() != null) applyVolume(e.getValue(), e.getKey());
        }
    }

    private void applyVolume(Clip c, String path) {
        if (!c.isControlSupported(FloatControl.Type.MASTER_GAIN)) return;
        FloatControl gain = (FloatControl) c.getControl(FloatControl.Type.MASTER_GAIN);
        float vol = masterVolume * (path.startsWith("ambient/") ? ambientGain : 1f);
        float db = vol <= 0.0001f ? gain.getMinimum()
            : (float) (20.0 * Math.log10(vol));
        gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
    }

    /** Dobiera jeden ambient do aktualnych warunkow pogodowych. */
    public void updateAmbient(Weather weather) {
        if (weather == null) return;
        String wanted;
        switch (weather.getType()) {
            case BLIZZARD:
                wanted = "ambient/blizzard_ambience.mp3";
                break;
            case SNOW:
                wanted = "ambient/snow_fall.mp3";
                break;
            default:
                wanted = weather.getWindSpeedMs() >= 14f
                    ? "ambient/winter_wind.mp3"
                    : "ambient/mountain_wind.mp3";
                break;
        }

        if (!wanted.equals(currentAmbient)) {
            if (currentAmbient != null) stop(currentAmbient);
            currentAmbient = wanted;
            loop(currentAmbient);
        }
    }

    /** Kroki i oddech zalezne od stanu wspinacza. */
    public void updatePlayer(float dt, Player player, Vitals vitals) {
        if (player == null || vitals == null) return;

        boolean moving = player.isOnGround() && player.getSpeed() > 0.65f;
        if (moving) {
            footstepTimer -= dt;
            if (footstepTimer <= 0f) {
                int variation = 1 + random.nextInt(14);
                play("player/footstep" + variation + ".mp3");
                footstepTimer = player.getActivity() == Vitals.Activity.SPRINT ? 0.34f
                    : player.getActivity() == Vitals.Activity.CLIMB ? 0.62f : 0.48f;
            }
        } else {
            footstepTimer = 0f;
        }

        String wantedBreathing = null;
        if (vitals.getOxygen() < 34f || vitals.getStamina() < 9f) {
            wantedBreathing = "player/panicked_breathing.mp3";
        } else if (player.getActivity() == Vitals.Activity.SPRINT
                || player.getActivity() == Vitals.Activity.CLIMB
                || vitals.getStamina() < 35f) {
            wantedBreathing = "player/fast_breathing.mp3";
        }

        if (wantedBreathing == null) {
            stopBreathing();
        } else if (!wantedBreathing.equals(currentBreathing)) {
            stopBreathing();
            currentBreathing = wantedBreathing;
            loop(currentBreathing);
        }

        // Sporadyczne pekanie lodu podczas intensywnej wspinaczki.
        iceTimer -= dt;
        if (player.getActivity() == Vitals.Activity.CLIMB && iceTimer <= 0f) {
            play("ambient/ice_shattering.mp3");
            iceTimer = 20f + random.nextFloat() * 25f;
        }
    }

    /**
     * Grzmot lawiny. Jesli istnieje plik ambient/avalanche.mp3, zostanie odtworzony; w przeciwnym
     * razie uzywamy istniejacego ice_shattering.mp3 (gra nie ma jeszcze osobnego nagrania).
     */
    public void playAvalanche(boolean ice) {
        Clip c = clip("ambient/avalanche.mp3");
        play(c != null ? "ambient/avalanche.mp3" : "ambient/ice_shattering.mp3");
    }

    public void stopPlayerSounds() {
        footstepTimer = 0f;
        stopBreathing();
    }

    private void stopBreathing() {
        if (currentBreathing != null) stop(currentBreathing);
        currentBreathing = null;
    }

    @Override
    public void close() {
        closed = true;
        synchronized (clips) {
            for (Clip c : clips.values()) {
                if (c != null) {
                    c.stop();
                    c.close();
                }
            }
            clips.clear();
        }
    }
}
