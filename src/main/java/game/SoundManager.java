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
                    applyVolume(clip);
                    return clip;
                }
            }
        } catch (Exception e) {
            System.err.println("[Audio] Nie mozna zaladowac " + path + ": " + e.getMessage());
            return null;
        }
    }

    private Clip clip(String path) {
        if (!clips.containsKey(path)) clips.put(path, load(path));
        return clips.get(path);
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
        Clip c = clips.get(path);
        if (c != null && c.isRunning()) {
            c.stop();
            c.setFramePosition(0);
        }
    }

    public void setMasterVolume(float volume) {
        masterVolume = Math.max(0f, Math.min(1f, volume));
        for (Clip c : clips.values()) if (c != null) applyVolume(c);
    }

    private void applyVolume(Clip c) {
        if (!c.isControlSupported(FloatControl.Type.MASTER_GAIN)) return;
        FloatControl gain = (FloatControl) c.getControl(FloatControl.Type.MASTER_GAIN);
        float db = masterVolume <= 0.0001f ? gain.getMinimum()
            : (float) (20.0 * Math.log10(masterVolume));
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
        for (Clip c : clips.values()) {
            if (c != null) {
                c.stop();
                c.close();
            }
        }
        clips.clear();
    }
}
