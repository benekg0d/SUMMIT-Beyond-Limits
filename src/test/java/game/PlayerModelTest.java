package game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Model postaci gracza (0.3.3): geometria, widok FPS bez glowy, poza dla stanow ruchu. Bez OpenGL. */
public class PlayerModelTest {

    private static final float X = 10f, Y = 50f, Z = -4f;
    private final float[] j = new float[3];

    private static PlayerModel posed(Player.ClimbState st, float speed, boolean onGround, boolean bracing, float yaw, float pitch) {
        PlayerModel m = new PlayerModel();
        for (int i = 0; i < 120; i++) m.update(1f / 60f, X, Y, Z, yaw, pitch, st, speed, onGround, bracing);
        return m;
    }

    private static float minY(MeshBuilder mb) {
        float min = Float.MAX_VALUE;
        for (int i = 1; i < mb.size(); i += MeshBuilder.FLOATS_PER_VERTEX) min = Math.min(min, mb.data()[i]);
        return min;
    }

    private static float maxY(MeshBuilder mb) {
        float max = -Float.MAX_VALUE;
        for (int i = 1; i < mb.size(); i += MeshBuilder.FLOATS_PER_VERTEX) max = Math.max(max, mb.data()[i]);
        return max;
    }

    @Test void buildsAllBodyPartsAndOmitsHeadInFirstPerson() {
        PlayerModel m = posed(Player.ClimbState.IDLE, 0f, true, false, 30f, 0f);
        MeshBuilder fps = new MeshBuilder(), full = new MeshBuilder();
        int fpsVerts = m.build(fps, false);
        int fullVerts = m.build(full, true);
        // bez stroju: nogi 2x(udo, podudzie, stopa), miednica, tulow, rece 2x(ramie, przedramie, dlon) = 14 prostopadloscianow
        assertEquals(14 * 36, fpsVerts);
        assertEquals(fpsVerts + 2 * 36, fullVerts);               // szyja + glowa
        assertTrue(maxY(fps) < Y + Player.EYE_HEIGHT - 0.05f, "tulow w widoku FPS musi byc ponizej oczu: " + maxY(fps));
        assertTrue(maxY(full) > Y + Player.EYE_HEIGHT, "glowa siega powyzej oczu: " + maxY(full));
        for (int i = 0; i < full.size(); i++) assertFalse(Float.isNaN(full.data()[i]) || Float.isInfinite(full.data()[i]), "NaN w " + i);
    }

    /** Kamera (near = 0.1 m) nie moze znalezc sie w srodku ani tuz przy siatce ciala - w zadnej pozie i przy zadnym nachyleniu. */
    @Test void bodyNeverComesCloserToEyeThanNearPlane() {
        Player.ClimbState[] states = {Player.ClimbState.IDLE, Player.ClimbState.SPRINTING, Player.ClimbState.CLIMBING,
                Player.ClimbState.SLIDING, Player.ClimbState.AIR};
        float worst = Float.MAX_VALUE;
        for (Player.ClimbState st : states)
            for (boolean brace : new boolean[]{false, true})
                for (float pitch = -89f; pitch <= 60f; pitch += 7f) {
                    PlayerModel m = new PlayerModel();
                    MeshBuilder mb = new MeshBuilder();
                    for (int i = 0; i < 90; i++) {
                        m.update(1f / 60f, X, Y, Z, 45f, pitch, st, st == Player.ClimbState.IDLE ? 0f : 5f, st != Player.ClimbState.AIR, brace);
                        if (i % 10 != 9) continue;
                        mb.reset();
                        m.build(mb, false);
                        float[] d = mb.data();
                        for (int v = 0; v < mb.size(); v += MeshBuilder.FLOATS_PER_VERTEX) {
                            float dx = d[v] - X, dy = d[v + 1] - (Y + Player.EYE_HEIGHT), dz = d[v + 2] - Z;
                            worst = Math.min(worst, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
                        }
                    }
                }
        assertTrue(worst > 0.14f, "najblizszy wierzcholek ciala " + worst + " m od oka");
    }

    @Test void standingFeetRestOnGroundAndEyesMatchCamera() {
        PlayerModel m = posed(Player.ClimbState.IDLE, 0f, true, false, 0f, 0f);
        MeshBuilder mb = new MeshBuilder();
        m.build(mb, true);
        assertEquals(Y, minY(mb), 0.03f);
        m.jointWorld(PlayerModel.HEAD, j);
        assertEquals(Y + Player.EYE_HEIGHT, j[1], 0.10f);        // srodek glowy na wysokosci oczu kamery
        m.jointWorld(PlayerModel.ANKLE_L, j);
        assertEquals(Y + PlayerModel.ANKLE_H, j[1], 0.01f);
    }

    @Test void bodyStaysBehindCameraAndFollowsYaw() {
        for (float yaw : new float[]{0f, 90f, 200f, 315f}) {
            PlayerModel m = posed(Player.ClimbState.IDLE, 0f, true, false, yaw, -60f);
            m.jointWorld(PlayerModel.CHEST, j);
            float fx = (float) Math.sin(Math.toRadians(yaw)), fz = -(float) Math.cos(Math.toRadians(yaw));
            float along = (j[0] - X) * fx + (j[2] - Z) * fz;
            assertTrue(along < -0.08f, "tulow za oczami przy yaw " + yaw + ": " + along);
            float[] l = new float[3], r = new float[3];
            m.jointWorld(PlayerModel.SHOULDER_L, l);
            m.jointWorld(PlayerModel.SHOULDER_R, r);
            float side = (r[0] - l[0]) * -fz + (r[2] - l[2]) * fx;      // wektor "w prawo" = (-fz, fx)
            assertTrue(side > 0.3f, "prawy bark po prawej stronie, yaw " + yaw);
        }
    }

    @Test void walkingSwingsLegsAndArmsInOpposition() {
        PlayerModel m = new PlayerModel();
        float maxDiff = 0f;
        boolean opposite = true;
        float[] kl = new float[3], kr = new float[3], wl = new float[3], wr = new float[3];
        for (int i = 0; i < 180; i++) {
            m.update(1f / 60f, X, Y, Z, 0f, 0f, Player.ClimbState.WALKING, 4f, true, false);
            m.jointWorld(PlayerModel.KNEE_L, kl); m.jointWorld(PlayerModel.KNEE_R, kr);
            m.jointWorld(PlayerModel.WRIST_L, wl); m.jointWorld(PlayerModel.WRIST_R, wr);
            float legs = -(kl[2] - kr[2]);            // przod = -Z przy yaw 0
            float arms = -(wl[2] - wr[2]);
            maxDiff = Math.max(maxDiff, Math.abs(legs));
            if (Math.abs(legs) > 0.15f && Math.abs(arms) > 0.05f && Math.signum(legs) == Math.signum(arms)) opposite = false;
        }
        assertTrue(maxDiff > 0.25f, "nogi wykonuja krok: " + maxDiff);
        assertTrue(opposite, "reka przeciwna do nogi");
    }

    @Test void climbingRaisesHandsAboveShoulders() {
        PlayerModel m = posed(Player.ClimbState.CLIMBING, 0.8f, true, false, 0f, 20f);
        float[] sh = new float[3];
        m.jointWorld(PlayerModel.SHOULDER_L, sh);
        m.jointWorld(PlayerModel.WRIST_L, j);
        assertTrue(j[1] > sh[1] + 0.25f, "dlon nad barkiem: " + (j[1] - sh[1]));
        m.jointWorld(PlayerModel.WRIST_R, j);
        assertTrue(j[1] > sh[1] + 0.15f);
    }

    @Test void bracingLowersHipsButKeepsFeetOnGround() {
        PlayerModel stand = posed(Player.ClimbState.IDLE, 0f, true, false, 0f, 0f);
        PlayerModel brace = posed(Player.ClimbState.IDLE, 0f, true, true, 0f, 0f);
        float[] a = new float[3];
        stand.jointWorld(PlayerModel.PELVIS, a);
        brace.jointWorld(PlayerModel.PELVIS, j);
        assertTrue(j[1] < a[1] - 0.2f, "przysiad obniza biodra: " + (a[1] - j[1]));
        MeshBuilder mb = new MeshBuilder();
        brace.build(mb, false);
        assertEquals(Y, minY(mb), 0.03f);
    }

    @Test void stateChangesAreSmoothed() {
        PlayerModel m = posed(Player.ClimbState.IDLE, 0f, true, false, 0f, 0f);
        float[] before = new float[3];
        m.jointWorld(PlayerModel.WRIST_L, before);
        m.update(1f / 60f, X, Y, Z, 0f, 0f, Player.ClimbState.CLIMBING, 0.5f, true, false);
        m.jointWorld(PlayerModel.WRIST_L, j);
        assertTrue(Math.abs(j[1] - before[1]) < 0.25f, "jedna klatka nie teleportuje dloni: " + (j[1] - before[1]));
        m.reset();
        m.update(1f / 60f, X, Y, Z, 0f, 0f, Player.ClimbState.CLIMBING, 0.5f, true, false);
        float[] sh = new float[3];
        m.jointWorld(PlayerModel.SHOULDER_L, sh);
        m.jointWorld(PlayerModel.WRIST_L, j);
        assertTrue(j[1] > sh[1], "po reset() poza od razu docelowa");
    }

    @Test void rebuildingEveryFrameReusesBuffer() {
        PlayerModel m = new PlayerModel();
        MeshBuilder mb = new MeshBuilder();
        float[] first = null;
        int size = -1;
        for (int i = 0; i < 300; i++) {
            m.update(1f / 60f, X, Y, Z, i * 1.5f, -30f, i % 100 < 50 ? Player.ClimbState.SPRINTING : Player.ClimbState.CLIMBING, 6f, true, false);
            mb.reset();
            m.build(mb, false);
            if (first == null) { first = mb.data(); size = mb.size(); }
            assertSame(first, mb.data(), "tablica wierzcholkow nie jest realokowana co klatke");
            assertEquals(size, mb.size(), "stala liczba wierzcholkow");
        }
    }
}
