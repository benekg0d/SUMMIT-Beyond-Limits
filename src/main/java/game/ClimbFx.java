package game;

/**
 * Reakcje wspinaczkowe dla kamery i HUD (0.2.3). Player wypelnia pola co klatke, CameraEffects je czyta.
 * Pola "kick*" to jednorazowe impulsy (np. potkniecie, urwany chwyt) - kamera zeruje je po odczycie.
 */
public final class ClimbFx {
    /** Ciagle wychylenie z rownowagi [stopnie]: przechyl i pochylenie. */
    public float swayRoll, swayPitch;
    /** 0..1: predkosc zsuwu (FOV, drzenie). */
    public float slide01;
    /** Podloze zsuwu: true = lod (gladko, swist), false = snieg (dudnienie). */
    public boolean slideOnIce;
    /** 0..1: drzenie rak przy niskiej wytrzymalosci. */
    public float tremor;
    /** 0..1: oglupienie po twardym ladowaniu / potkniecie. */
    public float stun01;
    /** Jednorazowe impulsy kamery [stopnie]. */
    public float kickRoll, kickPitch;

    public void kick(float roll, float pitch) {
        kickRoll += roll;
        kickPitch += pitch;
    }

    public void reset() {
        swayRoll = swayPitch = slide01 = tremor = stun01 = kickRoll = kickPitch = 0f;
        slideOnIce = false;
    }
}
