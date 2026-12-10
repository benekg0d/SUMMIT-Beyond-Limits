package game;

import javax.sound.sampled.*;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Dodatkowy system audio dla SUMMIT: Beyond Limits.
 * Dekodowanie MP3 zapewnia MP3SPI dodane jako zaleznosc Gradle.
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

    private Clip load(String path) {
        if (closed) return null;
        try {
            URL resource = getClass().getResource("/sounds/" + path);
            if (resource == null) {
                System.err.println("[Audio] Brak zasobu: /sounds/" + path);
                return null;
            }

            try (AudioInputStream encoded = AudioSystem.getAudioInputStream(resource)) {
                AudioFormat source = encoded.getFormat();
                AudioFormat pcm = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    source.getSampleRate(),
                    16,
                    source.getChannels(),
                    source.getChannels() * 2,
                    source.getSampleRate(),
                    false
                );

                try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm, encoded)) {
                    Clip clip = AudioSystem.getClip();
                    clip.open(decoded);
                    applyVolume(clip, path);
                    return clip;
                }
            }
        } catch (Exception e) {
            System.err.println("[Audio] Nie mozna zaladowac " + path + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Zwraca klip, dekodujac go przy pierwszym uzyciu. Dekodowanie (wolne) odbywa sie poza blokada, wiec
     * {@link #preload} moze dzialac w watku tla, gdy watek renderujacy odpytuje {@link #isLoaded}.
     */
    private Clip clip(String path) {
        synchronized (clips) {
            if (clips.containsKey(path)) return clips.get(path);
        }
        Clip c = load(path);
        synchronized (clips) {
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
