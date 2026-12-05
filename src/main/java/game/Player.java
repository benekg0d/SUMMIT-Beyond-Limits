package game;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Gracz FPS: chodzenie i wspinaczka po gladkim terenie (wysokosc z siatki trojkatow),
 * grawitacja, skok, wplyw wiatru i parametrow zyciowych. Stromo = wolniej i kosztem sil;
 * powyzej CLIMB_MAX zbocze jest scianą nie do przejscia.
 */
public class Player {

    public enum ClimbState {
        IDLE("Postój"), RESTING("Odpoczynek"), WALKING("Marsz"), STEEP("Strome podejście"),
        CLIMBING("Wspinaczka"), SPRINTING("Bieg"), EXHAUSTED("Wyczerpanie"),
        AIR("W powietrzu"), FALLING("Spadanie"), BLOCKED("Ściana – brak chwytów");

        public final String label;
        ClimbState(String label) { this.label = label; }
    }

    public static final float EYE_HEIGHT = 1.65f;
    private static final float RADIUS = 0.3f;
    private static final float WALK_SPEED = 5.5f;
    private static final float SPRINT_SPEED = 9f;
    private static final float GRAVITY = 26f;
    private static final float JUMP_SPEED = 8f;
    private static final float WALK_MAX_SLOPE = 0.95f;  // powyzej = wspinaczka (ok. 43 stopnie)
    private static final float CLIMB_MAX_SLOPE = 2.6f;  // powyzej = pionowa sciana (ok. 69 stopni)
    private static final float SNAP_DOWN = 0.6f;
    public static final float FATAL_IMPACT = 40f;

    private float x, y, z;
    private float vy;
    private boolean onGround = true;

    private ClimbState state = ClimbState.IDLE;
    private float slopeTan;            // nachylenie terenu pod stopami (tan)
    private float speedNow;            // aktualna predkosc pozioma (do kamery)
    private float restTimer;
    private float landingImpact;
    private boolean fatalFall;
    private boolean jumpedThisFrame;

    public Player(World world, float x, float z) {
        this.x = x;
        this.z = z;
        this.y = world.groundHeight(x, z);
    }

    public float getX() { return x; }
    public float getY() { return y; }
    public float getZ() { return z; }
    public float getEyeY() { return y + EYE_HEIGHT; }
    public ClimbState getState() { return state; }
    public float getSlopeTan() { return slopeTan; }
    public float getSlopeDegrees() { return (float) Math.toDegrees(Math.atan(slopeTan)); }
    public float getSpeed() { return speedNow; }
    public boolean isOnGround() { return onGround; }
    public float getVerticalSpeed() { return vy; }
    public float getAltitudeMeters() { return WorldGenerator.altitudeMeters(y); }

    public void teleport(World world, float nx, float nz) {
        x = nx;
        z = nz;
        y = world.groundHeight(x, z);
        vy = 0f;
        onGround = true;
        fatalFall = false;
        landingImpact = 0f;
    }

    /** Zewnetrzne przesuniecie (np. lawina) - z tymi samymi kolizjami co zwykly ruch. */
    public void shove(World world, float dx, float dz) {
        move(world, dx, 0f);
        move(world, 0f, dz);
    }

    /** Sila ostatniego ladowania (jednorazowo) - kamera robi "uderzenie". */
    public float consumeLandingImpact() {
        float v = landingImpact;
        landingImpact = 0f;
        return v;
    }

    public boolean consumeFatalFall() {
        boolean f = fatalFall;
        fatalFall = false;
        return f;
    }

    public boolean consumeJump() {
        boolean j = jumpedThisFrame;
        jumpedThisFrame = false;
        return j;
    }

    /** Aktywnosc do symulacji parametrow zyciowych. */
    public Vitals.Activity getActivity() {
        switch (state) {
            case SPRINTING: return Vitals.Activity.SPRINT;
            case CLIMBING:  return Vitals.Activity.CLIMB;
            case WALKING:
            case STEEP:     return Vitals.Activity.WALK;
            case AIR:
            case FALLING:   return Vitals.Activity.AIR;
            default:        return Vitals.Activity.REST;
        }
    }

    public void update(float dt, Input input, Camera camera, World world, Weather weather, Vitals vitals) {
        float forward = 0f, right = 0f;
        if (input.isDown(GLFW_KEY_W) || input.isDown(GLFW_KEY_UP)) forward += 1f;
        if (input.isDown(GLFW_KEY_S) || input.isDown(GLFW_KEY_DOWN)) forward -= 1f;
        if (input.isDown(GLFW_KEY_D) || input.isDown(GLFW_KEY_RIGHT)) right += 1f;
        if (input.isDown(GLFW_KEY_A) || input.isDown(GLFW_KEY_LEFT)) right -= 1f;

        // nachylenie pod stopami
        float gx = (world.groundHeight(x + 1f, z, y) - world.groundHeight(x - 1f, z, y)) * 0.5f;
        float gz = (world.groundHeight(x, z + 1f, y) - world.groundHeight(x, z - 1f, y)) * 0.5f;
        slopeTan = (float) Math.sqrt(gx * gx + gz * gz);
        if (onGround && y > world.groundHeight(x, z) + 0.9f) slopeTan = Math.min(slopeTan, 0.25f);   // stoimy na moscie

        boolean moving = forward != 0f || right != 0f;
        boolean wantSprint = input.isDown(GLFW_KEY_LEFT_SHIFT) && vitals.canSprint();
        boolean blocked = false;
        boolean climbing = false;
        boolean steep = false;
        float movedDist = 0f;

        if (moving) {
            float fx = camera.getForwardX();
            float fz = camera.getForwardZ();
            float dx = fx * forward + (-fz) * right;
            float dz = fz * forward + fx * right;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            dx /= len;
            dz /= len;

            // nachylenie w kierunku ruchu (dodatnie = pod gore)
            float ahead = world.groundHeight(x + dx * 1.2f, z + dz * 1.2f, y);
            float uphill = (ahead - world.groundHeight(x, z, y)) / 1.2f;

            // silny wiatr psuje chwyt: maksymalna stromizna do pokonania maleje o max. 40%
            float windGrip = clamp((weather.getWindSpeedMs() - 12f) / 30f, 0f, 0.4f);
            float maxSlope = Math.max(WALK_MAX_SLOPE, (vitals.canClimb() ? CLIMB_MAX_SLOPE : WALK_MAX_SLOPE) * (1f - windGrip));
            if (onGround && uphill > maxSlope) {
                blocked = true;                                    // za stromo / brak sil
            } else {
                float speed = wantSprint && uphill < WALK_MAX_SLOPE ? SPRINT_SPEED : WALK_SPEED;
                if (onGround && uphill > 0f) {
                    speed /= 1f + 0.8f * (float) Math.pow(uphill, 1.3);   // pod gore wolniej
                    climbing = uphill > WALK_MAX_SLOPE;
                    steep = uphill > 0.5f;
                } else if (onGround && uphill < -0.5f) {
                    speed *= 1f + Math.min(0.25f, -uphill * 0.1f);       // w dol troche szybciej
                }
                if (vitals.isExhausted()) speed *= 0.55f;
                if (vitals.getOxygen() < 60f) speed *= 0.75f + 0.25f * (vitals.getOxygen() / 60f);

                // wiatr: pod wiatr wolniej, z wiatrem lekko szybciej
                float wind = weather.getWindSpeedMs();
                float along = dx * weather.windToX() + dz * weather.windToZ();
                speed *= clamp(1f + 0.012f * wind * along, 0.5f, 1.15f);

                float step = speed * dt;
                float ox = x, oz = z;
                move(world, dx * step, 0f);   // osobno osie = slizganie po przeszkodach
                move(world, 0f, dz * step);
                movedDist = (float) Math.sqrt((x - ox) * (x - ox) + (z - oz) * (z - oz));
                if (movedDist < step * 0.2f) blocked = true;
            }
            if (!wantSprint && !climbing) { /* marsz */ }
        }
        speedNow = dt > 0f ? movedDist / dt : 0f;

        // wiatr spycha gracza przy silnych podmuchach; na stromiznach i w powietrzu mocniej
        float wind = weather.getWindSpeedMs();
        if (wind > 14f) {
            float airK = onGround ? 1f : 1.8f;
            float slopeK = 1f + 0.5f * Math.min(slopeTan, 2f);
            float push = (wind - 14f) * 0.045f * dt * airK * slopeK * (0.7f + 0.6f * weather.getGust());
            move(world, weather.windToX() * push, 0f);
            move(world, 0f, weather.windToZ() * push);
        }

        // skok
        jumpedThisFrame = false;
        if (input.isDown(GLFW_KEY_SPACE) && onGround && !vitals.isExhausted() && vitals.getStamina() > 8f) {
            vy = JUMP_SPEED;
            onGround = false;
            vitals.spend(8f);
            jumpedThisFrame = true;
        }

        // fizyka pionowa
        float ground = world.groundHeight(x, z, y);
        if (onGround && vy <= 0f && y - ground <= SNAP_DOWN) {
            y = ground;                       // idziemy po terenie (w gore i w dol)
        } else {
            vy -= GRAVITY * dt;
            y += vy * dt;
            if (onGround) onGround = false;
            if (y <= ground && vy <= 0f) {
                float impact = -vy;
                y = ground;
                vy = 0f;
                onGround = true;
                if (impact > 9f) {
                    landingImpact = impact;
                    if (impact > 12f) vitals.spend((impact - 12f) * 2.5f);
                    if (impact > FATAL_IMPACT) fatalFall = true;
                }
            }
        }
        if (y < ground) y = ground; // nigdy nie wchodzimy pod teren

        // stan wspinaczkowy
        if (!onGround) {
            state = vy < -8f ? ClimbState.FALLING : ClimbState.AIR;
        } else if (moving && blocked && slopeTan > WALK_MAX_SLOPE) {
            state = ClimbState.BLOCKED;
        } else if (vitals.isExhausted() && (moving || vitals.getStamina() < 20f)) {
            state = ClimbState.EXHAUSTED;
        } else if (moving && !blocked && climbing) {
            state = ClimbState.CLIMBING;
        } else if (moving && !blocked && wantSprint) {
            state = ClimbState.SPRINTING;
        } else if (moving && !blocked && steep) {
            state = ClimbState.STEEP;
        } else if (moving && !blocked) {
            state = ClimbState.WALKING;
        } else {
            restTimer += dt;
            state = restTimer > 3f ? ClimbState.RESTING : ClimbState.IDLE;
        }
        if (moving || !onGround) restTimer = 0f;
    }

    private void move(World world, float dx, float dz) {
        if (dx == 0f && dz == 0f) return;
        float nx = x + dx;
        float nz = z + dz;
        if (world.hitsTree(nx, nz, RADIUS)) return;

        float newGround = world.groundHeight(nx, nz, y);
        float rise = newGround - y;
        float run = (float) Math.sqrt(dx * dx + dz * dz);
        if (rise > 0.05f) {
            // sciana w locie albo ponad limit wspinaczki
            if (!onGround || rise > run * CLIMB_MAX_SLOPE + 0.05f) return;
        }
        x = nx;
        z = nz;
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
