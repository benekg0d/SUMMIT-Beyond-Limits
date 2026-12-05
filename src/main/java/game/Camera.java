package game;

import org.joml.Matrix4f;

/**
 * Kamera FPS: pozycja = oczy gracza, yaw/pitch z myszy, rzut perspektywiczny.
 * Oprocz "czystego" celowania ma warstwe efektow (bujanie, przechyl, drzenie, FOV) - ustawiana
 * przez CameraEffects. Kierunek ruchu gracza zawsze liczony jest z czystego yaw.
 */
public class Camera {

    private static final float NEAR = 0.1f;
    private static final float FAR = 1400f;
    private static final float MAX_PITCH = 89f;

    private float yaw = 45f;     // 0 = patrzymy w -Z (polnoc), rosnie w prawo (wschod = +X)
    private float pitch = -10f;  // dodatni = w gore
    private float aspect = 16f / 9f;
    private float baseFov = 75f;
    private float ex, ey, ez;

    // warstwa efektow
    private float fxFovBonus, fxRoll, fxPitch, fxYaw, fxUp, fxRight;

    private final Matrix4f view = new Matrix4f();
    private final Matrix4f projection = new Matrix4f();

    public Camera() {
        recompute();
    }

    public void rotate(float deltaYaw, float deltaPitch) {
        yaw = (yaw + deltaYaw) % 360f;
        if (yaw < 0f) yaw += 360f;
        pitch = Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch + deltaPitch));
        recompute();
    }

    public void setAngles(float yaw, float pitch) {
        this.yaw = ((yaw % 360f) + 360f) % 360f;
        this.pitch = Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch));
        recompute();
    }

    public void setAspect(int width, int height) {
        if (height > 0) aspect = (float) width / height;
        recompute();
    }

    public void setBaseFov(float fov) {
        baseFov = fov;
        recompute();
    }

    public void setPosition(float x, float y, float z) {
        ex = x;
        ey = y;
        ez = z;
        recompute();
    }

    /** Efekty: dFov (stopnie), roll/pitch/yaw (stopnie), up/right - przesuniecie oczu (jednostki swiata). */
    public void setEffects(float dFov, float roll, float pitchOff, float yawOff, float up, float right) {
        fxFovBonus = dFov;
        fxRoll = roll;
        fxPitch = pitchOff;
        fxYaw = yawOff;
        fxUp = up;
        fxRight = right;
        recompute();
    }

    public void clearEffects() {
        setEffects(0, 0, 0, 0, 0, 0);
    }

    private void recompute() {
        float yr = (float) Math.toRadians(yaw + fxYaw);
        float p = Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch + fxPitch));
        float pr = (float) Math.toRadians(p);
        float cp = (float) Math.cos(pr);
        float fx = (float) Math.sin(yr) * cp;
        float fy = (float) Math.sin(pr);
        float fz = -(float) Math.cos(yr) * cp;

        // baza kamery: right = f x worldUp, up = right x f
        float rx = -fz, rz = fx;                       // f x (0,1,0) = (-fz, 0, fx)
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl < 1e-5f) { rx = 1f; rz = 0f; rl = 1f; }
        rx /= rl;
        rz /= rl;
        // up = right x forward, gdzie right = (rx, 0, rz)
        float ux = -rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy;

        float roll = (float) Math.toRadians(fxRoll);
        float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        float upX = ux * cr + rx * sr;
        float upY = uy * cr;
        float upZ = uz * cr + rz * sr;

        float px = ex + ux * fxUp + rx * fxRight;
        float py = ey + uy * fxUp;
        float pz = ez + uz * fxUp + rz * fxRight;

        view.identity().lookAt(px, py, pz, px + fx, py + fy, pz + fz, upX, upY, upZ);
        projection.identity().perspective((float) Math.toRadians(baseFov + fxFovBonus), aspect, NEAR, FAR);
    }

    /** Poziomy kierunek "do przodu" (do ruchu gracza) - bez efektow. */
    public float getForwardX() { return (float) Math.sin(Math.toRadians(yaw)); }

    public float getForwardZ() { return -(float) Math.cos(Math.toRadians(yaw)); }

    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }
    public Matrix4f getView() { return view; }
    public Matrix4f getProjection() { return projection; }
    public float getX() { return ex; }
    public float getY() { return ey; }
    public float getZ() { return ez; }
}
