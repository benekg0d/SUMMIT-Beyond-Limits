package game;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Gracz FPS: chodzenie i wspinaczka po gladkim terenie (wysokosc z siatki trojkatow), grawitacja,
 * skok, wiatr i parametry zyciowe. Od 0.2.3 wspinaczka jest glowna mechanika - Player spina systemy:
 *
 *  - {@link SurfaceType}: podloze (swiezy/twardy snieg, lod) decyduje o przyczepnosci, chwytach i upadkach,
 *  - {@link SlipSystem}: poslizgi na stromych/oblodzonych stokach i hamowanie (Ctrl),
 *  - {@link BalanceSystem}: utrata rownowagi w podmuchach, zmeczeniu, na wiszacym moscie,
 *  - {@link ClimbingSystem}: chwyty, punkty podparcia, rece (osobna wytrzymalosc),
 *  - kontrolowane schodzenie (Ctrl + ruch w dol stromego stoku),
 *  - pęd w powietrzu i po slizgu, lepsza fizyka ladowania (normalna terenu, amortyzacja podloza, przewrot, zsuw po ladowaniu).
 */
public class Player {

    public enum ClimbState {
        IDLE("Postój"), RESTING("Odpoczynek"), WALKING("Marsz"), STEEP("Strome podejście"),
        CLIMBING("Wspinaczka"), DESCENDING("Kontrolowane schodzenie"), SPRINTING("Bieg"), EXHAUSTED("Wyczerpanie"),
        AIR("W powietrzu"), FALLING("Spadanie"), SLIDING("Poślizg!"), STUMBLING("Utrata równowagi"),
        BLOCKED("Ściana – brak chwytów");

        public final String label;
        ClimbState(String label) { this.label = label; }
    }

    public static final float EYE_HEIGHT = 1.65f;
    private static final float RADIUS = 0.3f;
    private static final float WALK_SPEED = 5.5f;
    private static final float SPRINT_SPEED = 9f;
    private static final float GRAVITY = 26f;
    private static final float JUMP_SPEED = 8f;
    private static final float MAX_FALL_SPEED = 55f;
    public static final float WALK_MAX_SLOPE = 0.95f;   // powyzej = wspinaczka (ok. 43 stopnie)
    private static final float CLIMB_MAX_SLOPE = 2.6f;  // absolutna pionowa sciana (ok. 69 stopni)
    private static final float SNAP_DOWN = 0.6f;
    public static final float FATAL_IMPACT = 40f;

    private float x, y, z;
    private float vy;
    private float vx, vz;                    // pęd poziomy: potkniecie, lot po zsuwie, ladowanie
    private boolean onGround = true;
    /** Sprzet (0.3.1): ustawiany co klatke przez Expedition; domyslnie pelny zestaw = dotychczasowa fizyka. */
    public GearEffects gear = GearEffects.NEUTRAL;

    private ClimbState state = ClimbState.IDLE;
    private float slopeTan;
    private float speedNow;
    private float restTimer;
    private float landingImpact;
    private boolean fatalFall;
    private boolean jumpedThisFrame;
    private float stunTimer;
    private float peakY;
    private boolean bracing;
    private int stumbleCount, slideCount;

    private SurfaceType surface = SurfaceType.HARD_SNOW;
    private final float[] normal = new float[3];
    private final SlipSystem slip = new SlipSystem();
    private final BalanceSystem balance = new BalanceSystem();
    private final ClimbingSystem climb;
    private final ClimbFx fx = new ClimbFx();
    private final SlipSystem.Ctx slipCtx = new SlipSystem.Ctx();
    private final BalanceSystem.Ctx balCtx = new BalanceSystem.Ctx();
    private final ClimbingSystem.Ctx climbCtx = new ClimbingSystem.Ctx();

    private final ArrayDeque<String> notices = new ArrayDeque<>();
    private final Map<String, Float> noticeCooldown = new HashMap<>();

    public Player(World world, float x, float z) {
        this.x = x;
        this.z = z;
        this.y = world.groundHeight(x, z);
        this.climb = new ClimbingSystem(world.getGenerator(), world.getSeed());
    }

    // ------------------------------------------------------------ odczyt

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

    public SurfaceType getSurface() { return surface; }
    public SlipSystem getSlip() { return slip; }
    public BalanceSystem getBalance() { return balance; }
    public ClimbingSystem getClimbing() { return climb; }
    public ClimbFx getClimbFx() { return fx; }
    public boolean isBracing() { return bracing; }
    public int getStumbleCount() { return stumbleCount; }
    public int getSlideCount() { return slideCount; }
    public boolean isStunned() { return stunTimer > 0f; }
    public float getMomentum() { return (float) Math.sqrt(vx * vx + vz * vz); }

    /** Komunikat dla gracza (albo null). Odczyt zdejmuje z kolejki. */
    public String consumeNotice() { return notices.poll(); }

    private void notify(String key, String text, float cooldown) {
        Float cd = noticeCooldown.get(key);
        if (cd != null && cd > 0f) return;
        noticeCooldown.put(key, cooldown);
        notices.add(text);
    }

    public void teleport(World world, float nx, float nz) {
        x = nx;
        z = nz;
        y = world.groundHeight(x, z);
        vy = 0f;
        vx = vz = 0f;
        onGround = true;
        fatalFall = false;
        landingImpact = 0f;
        stunTimer = 0f;
        slip.reset();
        balance.reset();
        climb.reset();
        fx.reset();
    }

    /** Debug/testy: unosi gracza o `meters` ponad teren (swobodny spadek z zachowaniem pedu). */
    public void debugLift(float meters) {
        y += meters;
        onGround = false;
        peakY = y;
        vy = 0f;
    }

    /** Zewnetrzne przesuniecie (np. lawina) - z tymi samymi kolizjami co zwykly ruch. */
    public void shove(World world, float dx, float dz) {
        moveFree(world, dx, dz);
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
            case SPRINTING:  return Vitals.Activity.SPRINT;
            case CLIMBING:   return Vitals.Activity.CLIMB;
            case DESCENDING: return Vitals.Activity.DESCEND;
            case SLIDING:    return Vitals.Activity.SLIDE;
            case WALKING:
            case STEEP:
            case STUMBLING:  return Vitals.Activity.WALK;
            case AIR:
            case FALLING:    return Vitals.Activity.AIR;
            default:         return Vitals.Activity.REST;
        }
    }

    // ------------------------------------------------------------ aktualizacja

    public void update(float dt, Input input, Camera camera, World world, Weather weather, Vitals vitals) {
        for (Map.Entry<String, Float> e : noticeCooldown.entrySet()) e.setValue(e.getValue() - dt);
        if (stunTimer > 0f) stunTimer -= dt;
        float stunK = stunTimer > 0f ? 0.35f : 1f;

        float forward = 0f, right = 0f;
        if (input.isDown(GLFW_KEY_W) || input.isDown(GLFW_KEY_UP)) forward += 1f;
        if (input.isDown(GLFW_KEY_S) || input.isDown(GLFW_KEY_DOWN)) forward -= 1f;
        if (input.isDown(GLFW_KEY_D) || input.isDown(GLFW_KEY_RIGHT)) right += 1f;
        if (input.isDown(GLFW_KEY_A) || input.isDown(GLFW_KEY_LEFT)) right -= 1f;
        bracing = input.isDown(GLFW_KEY_LEFT_CONTROL) || input.isDown(GLFW_KEY_RIGHT_CONTROL);
        boolean sliding = slip.isSliding();

        // ---- teren i podloze pod stopami
        float gx = (world.groundHeight(x + 1f, z, y) - world.groundHeight(x - 1f, z, y)) * 0.5f;
        float gz = (world.groundHeight(x, z + 1f, y) - world.groundHeight(x, z - 1f, y)) * 0.5f;
        slopeTan = (float) Math.sqrt(gx * gx + gz * gz);
        boolean onDeck = onGround && y > world.groundHeight(x, z) + 0.9f;      // stoimy na moscie
        if (onDeck) slopeTan = Math.min(slopeTan, 0.25f);
        surface = onDeck ? SurfaceType.LADDER : world.surfaceAt(x, z, normal);
        boolean roped = !onDeck && onGround && world.hasRopeSupport(x, z);
        vitals.setEffortMul(surface.effortMul);

        float wind = weather.getWindSpeedMs();
        float windK = clamp((wind - 8f) / 20f, 0f, 1f);
        float gust = weather.getGust();

        // ---- zamiar ruchu i kierunek wzgledem stoku
        boolean hasDir = (forward != 0f || right != 0f);
        float dx = 0f, dz = 0f, uphill = 0f;
        if (hasDir) {
            float fx0 = camera.getForwardX();
            float fz0 = camera.getForwardZ();
            dx = fx0 * forward + (-fz0) * right;
            dz = fz0 * forward + fx0 * right;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            dx /= len;
            dz /= len;
            float ahead = world.groundHeight(x + dx * 1.2f, z + dz * 1.2f, y);
            uphill = (ahead - world.groundHeight(x, z, y)) / 1.2f;     // dodatnie = pod gore
        }
        boolean moving = hasDir && !sliding;
        boolean downhill = hasDir && uphill < -0.35f;
        boolean steepDown = hasDir && uphill < -WALK_MAX_SLOPE;
        boolean controlled = bracing && downhill;                      // kontrolowane schodzenie
        float uncontrolled = (steepDown && !bracing && onGround && !sliding && !onDeck) ? 1f : 0f;
        boolean wantSprint = input.isDown(GLFW_KEY_LEFT_SHIFT) && vitals.canSprint() && !bracing;
        boolean onWall = onGround && !onDeck && slopeTan > WALK_MAX_SLOPE && !sliding;

        boolean blocked = false, climbing = false, steep = false;
        float movedDist = 0f;

        if (moving && !sliding) {
            float windGrip = clamp((wind - 12f) / 30f, 0f, 0.4f);
            boolean grip = vitals.canClimb() && (!vitals.isArmsExhausted() || roped);
            float base = grip ? Math.min(CLIMB_MAX_SLOPE, surface.maxClimbSlope * gear.climbMul(surface)) : WALK_MAX_SLOPE;
            float maxSlope = Math.max(WALK_MAX_SLOPE, base * (1f - windGrip));
            if (roped) maxSlope = Math.max(maxSlope, 2.4f);              // lina stala pozwala wejsc wyzej
            if (onGround && uphill > maxSlope) {
                blocked = true;                                          // za stromo / brak sil / brak chwytow
            } else {
                float speed = wantSprint && uphill < WALK_MAX_SLOPE ? SPRINT_SPEED : WALK_SPEED;
                speed *= surface.speedMul * gear.loadSpeed();
                if (onGround && uphill > 0f) {
                    speed /= 1f + 0.8f * (float) Math.pow(uphill, 1.3);
                    climbing = uphill > WALK_MAX_SLOPE;
                    steep = uphill > 0.5f;
                    if (climbing) {
                        float sup = climb.isActive() ? climb.getSupport() : 0.8f;
                        speed *= 0.45f + 0.55f * sup;                    // slabe chwyty = wolniej
                    }
                } else if (onGround && uphill < -0.5f) {
                    speed *= controlled ? 0.5f : 1f + Math.min(0.25f, -uphill * 0.1f);
                }
                if (bracing && !controlled) speed *= 0.6f;               // schylony marsz
                if (vitals.isExhausted()) speed *= 0.55f;
                if (vitals.getOxygen() < 60f) speed *= 0.75f + 0.25f * (vitals.getOxygen() / 60f);
                if (!onGround) speed *= 0.3f;                            // w locie sterowanie ograniczone
                speed *= stunK;

                float along = dx * weather.windToX() + dz * weather.windToZ();
                speed *= clamp(1f + 0.012f * wind * along, 0.5f, 1.15f);

                float step = speed * dt;
                float ox = x, oz = z;
                move(world, dx * step, 0f);
                move(world, 0f, dz * step);
                movedDist = (float) Math.sqrt((x - ox) * (x - ox) + (z - oz) * (z - oz));
                if (movedDist < step * 0.2f) blocked = true;
            }
        }
        speedNow = (dt > 0f && !sliding) ? movedDist / dt : 0f;

        // ---- chwyty i punkty podparcia (wspinaczka), rece
        climbCtx.surface = surface;
        climbCtx.x = x;
        climbCtx.z = z;
        climbCtx.dirX = hasDir ? dx : camera.getForwardX();
        climbCtx.dirZ = hasDir ? dz : camera.getForwardZ();
        climbCtx.slopeTan = slopeTan;
        climbCtx.active = onWall;
        climbCtx.moving = moving && !blocked;
        climbCtx.descending = controlled;
        climbCtx.movedDist = movedDist;
        climbCtx.roped = roped;
        climbCtx.brace = bracing;
        climbCtx.windK = windK;
        climbCtx.gust = gust;
        climbCtx.cold = vitals.cold();
        climbCtx.legStamina = vitals.getStamina();
        if (sliding) {
            vitals.updateArms(dt, slip.isArresting() ? 14f : 0f, slip.isArresting() ? 0f : 1f);    // hamowanie kosztuje rece
        } else {
            climb.update(dt, climbCtx, vitals);
        }
        int failed = climb.consumeHoldFailed();
        if (failed >= 0) {
            notify("holdfail", "Chwyt się urwał!", 2f);
            fx.kick((failed % 2 == 0 ? -1f : 1f) * 2f, -4f);
            vitals.spendArms(4f);
            slip.addPulse(climb.getSupport() < 0.4f ? 0.5f : 0.15f);
        }
        if (climb.consumeGripLost() && onGround && !slip.isSliding()) {
            notify("griplost", "Ręce puszczają! Ctrl – hamuj!", 4f);
            slip.startSlide(1.5f, 0f, 0f, gx, gz);
        }
        if (climb.consumeArmsWarning(vitals)) notify("armswarn", "Ręce drżą – znajdź miejsce na odpoczynek", 20f);

        // ---- równowaga (wiatr, zmeczenie, most)
        balCtx.windX = weather.windToX() * wind;
        balCtx.windZ = weather.windToZ() * wind;
        balCtx.gust = gust;
        balCtx.yawRad = (float) Math.toRadians(camera.getYaw());
        balCtx.surface = surface;
        balCtx.onGround = onGround;
        balCtx.brace = bracing;
        balCtx.climbing = onWall;
        balCtx.onBridge = onDeck;
        balCtx.moving = moving;
        balCtx.fatigue = vitals.fatigue();
        balCtx.hypoxia = vitals.hypoxia();
        balCtx.cold = vitals.cold();
        balCtx.slopeTan = slopeTan;
        balance.update(dt, balCtx);
        if (balance.consumeStumble()) onStumble(vitals, onWall, onDeck);

        // ---- poslizg: ryzyko, zsuw, hamowanie
        slipCtx.surface = surface;
        slipCtx.slopeTan = slopeTan;
        slipCtx.gradX = gx;
        slipCtx.gradZ = gz;
        slipCtx.onGround = onGround;
        slipCtx.slopeMul = gear.slipSlopeMul(surface);
        slipCtx.arrestMul = gear.arrestMul();
        slipCtx.harness = gear.harness;
        slipCtx.moving = moving && !blocked;
        slipCtx.moveSpeed = dt > 0f ? movedDist / dt : 0f;
        slipCtx.brace = bracing;
        slipCtx.controlledDescent = controlled;
        slipCtx.roped = roped;
        slipCtx.hanging = onWall;
        slipCtx.support = onWall ? climb.getSupport() : 0f;
        slipCtx.windK = windK;
        slipCtx.gust = gust;
        slipCtx.fatigue = vitals.fatigue();
        slipCtx.arms = vitals.getArms();
        slipCtx.steer = right;
        slipCtx.uncontrolledDescent = uncontrolled;
        slip.update(dt, slipCtx);
        if (slip.consumeStarted()) {
            slideCount++;
            vitals.spend(3f);
            fx.kick(0f, -5f);
            notify("slip", slip.getSpeed() > 3f ? "Poślizg! Ctrl – hamuj czekanem" : "Tracisz przyczepność – Ctrl: hamuj", 5f);
        }
        if (slip.consumeEnded() && slip.wasSafeEnd() && slip.getLastPeakSpeed() > 6f) {
            notify("slipend", "Wyhamowano", 3f);
        }
        if (slip.isSliding()) {
            float ox = x, oz = z;
            float ex = slip.getVelX() * dt, ez = slip.getVelZ() * dt;
            moveFree(world, ex, ez);
            float moved = (float) Math.sqrt((x - ox) * (x - ox) + (z - oz) * (z - oz));
            float want = (float) Math.sqrt(ex * ex + ez * ez);
            if (want > 0.01f && moved < want * 0.4f && slip.getSpeed() > 3f) onCrash(vitals);
        }

        // ---- pęd (potkniecie, lot, ladowanie) i wiatr
        if (!slip.isSliding() && (Math.abs(vx) + Math.abs(vz)) > 0.02f) {
            moveFree(world, vx * dt, vz * dt);
            float decay = onGround ? 2f + 6f * surface.traction : 0.12f;   // na lodzie pęd trwa dluzej
            float k = (float) Math.exp(-decay * dt);
            vx *= k;
            vz *= k;
        } else if (!slip.isSliding()) {
            vx = vz = 0f;
        }
        float pushWind = onDeck ? wind - 8f : wind;                     // na moscie poręcze przejmuja czesc obciazenia
        if (pushWind > 14f) {
            float airK = onGround ? (onDeck ? 0.35f : 1f) : 1.8f;
            float slopeK = 1f + 0.5f * Math.min(slopeTan, 2f);
            float push = (pushWind - 14f) * 0.045f * dt * airK * slopeK * (0.7f + 0.6f * gust) * (bracing ? 0.5f : 1f);
            move(world, weather.windToX() * push, 0f);
            move(world, 0f, weather.windToZ() * push);
        }

        // ---- skok
        jumpedThisFrame = false;
        if (input.isDown(GLFW_KEY_SPACE) && onGround && !slip.isSliding() && stunTimer <= 0f && slopeTan <= WALK_MAX_SLOPE
                && !vitals.isExhausted() && vitals.getStamina() > 8f) {
            vy = JUMP_SPEED * (surface == SurfaceType.FRESH_SNOW ? 0.85f : 1f);
            onGround = false;
            peakY = y;
            vitals.spend(8f);
            jumpedThisFrame = true;
        }

        // ---- fizyka pionowa i ladowanie
        float ground = world.groundHeight(x, z, y);
        float snap = SNAP_DOWN;
        if (slip.isSliding()) snap = Math.max(snap, slip.getSpeed() * dt * (slopeTan + 0.5f) + 0.3f);   // zsuw "przykleja sie" do terenu
        if (onGround && vy <= 0f && y - ground <= snap) {
            y = ground;
        } else {
            if (onGround) {                                   // opuszczamy ziemie (krawedz, skok)
                onGround = false;
                peakY = Math.max(peakY, y);
                if (slip.isSliding()) {                       // zsuw przechodzi w lot z zachowaniem pedu
                    vx = slip.getVelX();
                    vz = slip.getVelZ();
                    slip.endSlide(false);
                }
            }
            vy = Math.max(-MAX_FALL_SPEED, vy - GRAVITY * dt);
            y += vy * dt;
            peakY = Math.max(peakY, y);
            if (y <= ground && vy <= 0f) land(vitals, ground, gx, gz);
        }
        if (y < ground) y = ground;                           // nigdy nie wchodzimy pod teren

        // ---- stan wspinaczkowy
        if (!onGround) {
            state = vy < -8f ? ClimbState.FALLING : ClimbState.AIR;
        } else if (slip.isSliding()) {
            state = ClimbState.SLIDING;
        } else if (stunTimer > 0.15f) {
            state = ClimbState.STUMBLING;
        } else if (moving && blocked && slopeTan > WALK_MAX_SLOPE) {
            state = ClimbState.BLOCKED;
        } else if (vitals.isExhausted() && (moving || vitals.getStamina() < 20f)) {
            state = ClimbState.EXHAUSTED;
        } else if (moving && !blocked && controlled && slopeTan > 0.5f) {
            state = ClimbState.DESCENDING;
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

        updateFx(vitals);
    }

    // ------------------------------------------------------------ zdarzenia

    private void onStumble(Vitals vitals, boolean onWall, boolean onDeck) {
        stumbleCount++;
        float s = balance.getStumbleStrength();
        float k = (bracing ? 0.5f : 1f) * (onDeck ? 0.5f : 1f);
        // na moscie poręcze zatrzymuja lekkie potkniecia; dopiero mocne szarpniecie wypycha za krawedz
        if (!onDeck || s >= 1.15f) {
            vx += balance.getStumbleWorldX() * 2.6f * s * k;
            vz += balance.getStumbleWorldZ() * 2.6f * s * k;
        }
        vitals.spend(3f * s);
        if (onWall) vitals.spendArms(5f * s);
        slip.addPulse((slopeTan > 0.3f ? 0.45f : 0.10f) * s * (1.2f - surface.traction));
        stunTimer = Math.max(stunTimer, 0.35f * s);
        fx.kick(balance.getStumbleDirRight() * 5f * s, -balance.getStumbleDirForward() * 3f * s);
        notify("stumble", onDeck ? "Most się chwieje – kucnij (Ctrl)!" : "Podmuch wytrąca Cię z równowagi – kucnij (Ctrl)", 6f);
    }

    private void onCrash(Vitals vitals) {
        float impact = slip.crash();
        if (impact > 3f) slip.endSlide(false);                       // uderzenie konczy zsuw (nie odbija sie w kolko)
        vitals.spend(impact * 0.8f);
        vitals.spendArms(impact * 0.5f);
        fx.kick(0f, -Math.min(8f, impact * 0.5f));
        if (impact > 12f) stunTimer = Math.max(stunTimer, 0.8f);
        landingImpact = Math.max(landingImpact, impact * 0.8f);
        notify("crash", "Uderzenie w przeszkodę!", 3f);
    }

    /**
     * Ladowanie: sila uderzenia to skladowa predkosci PROSTOPADLA do terenu (nie sam spadek),
     * zmniejszona/zwiekszona przez podloze (swiezy snieg amortyzuje, lod nie) i przewrot (Ctrl).
     * Skladowa styczna przechodzi w zsuw (stromo lub na lodzie) albo w pęd.
     */
    private void land(Vitals vitals, float ground, float gx, float gz) {
        float nxs = -gx, nys = 1f, nzs = -gz;
        float nl = (float) Math.sqrt(nxs * nxs + nys * nys + nzs * nzs);
        nxs /= nl; nys /= nl; nzs /= nl;
        float vn = vx * nxs + vy * nys + vz * nzs;                 // < 0 = w teren
        float impactN = Math.max(0f, -vn);
        float impact = impactN * surface.impactMul * gear.impactMul;
        boolean roll = bracing && vitals.getStamina() > 10f && impact < 30f;
        if (roll) {                                                // przewrot amortyzuje
            impact *= 0.75f;
            vitals.spend(4f);
        }
        float tx = vx - vn * nxs, tz = vz - vn * nzs;              // styczna (pozioma skladowa)
        float tspeed = (float) Math.sqrt(tx * tx + tz * tz);

        y = ground;
        vy = 0f;
        onGround = true;
        float fall = Math.max(0f, peakY - ground);
        peakY = ground;

        if (impact > 9f) {
            landingImpact = impact;
            if (impact > 12f) vitals.spend((impact - 12f) * 2.5f);
            vitals.spendArms(impact * 0.5f);
            if (impact > 14f) stunTimer = Math.max(stunTimer, Math.min(1.2f, 0.4f + (impact - 14f) * 0.06f));
            if (impact > FATAL_IMPACT) fatalFall = true;
            fx.kick(0f, -Math.min(10f, impact * 0.4f));
            if (fall > 6f) notify("landing", "Twarde lądowanie!", 3f);
        }
        if (tspeed > 2.5f && (slopeTan > 0.2f || surface == SurfaceType.ICE)) {
            slip.startSlide(tspeed * (roll ? 0.6f : 1f), tx, tz, gx, gz);   // energia przechodzi w zsuw
            vx = vz = 0f;
        } else {
            vx = tx * 0.3f;
            vz = tz * 0.3f;
        }
    }

    private void updateFx(Vitals vitals) {
        float lim = Math.max(0.25f, balance.getLimit());
        fx.swayRoll = balance.getSwayRight() / lim * 4f;
        fx.swayPitch = -balance.getSwayForward() / lim * 2.5f;
        fx.slide01 = clamp(slip.getSpeed() / 20f, 0f, 1f);
        fx.slideOnIce = surface == SurfaceType.ICE;
        float arms = vitals.getArms();
        fx.tremor = clamp((ClimbingSystem.ARMS_WARN - arms) / ClimbingSystem.ARMS_WARN, 0f, 1f);
        fx.stun01 = clamp(stunTimer / 0.8f, 0f, 1f);
    }

    // ------------------------------------------------------------ ruch

    /**
     * Ruch bez rozbijania na osie (zsuw, pęd, lawina): jeden krok wypadkowy. Rozbicie na X i Z
     * powodowalo, ze przy duzej predkosci na stromym stoku jedna os "wchodzila pod sciane" i byla
     * blokowana, choc wypadkowy ruch prowadzil w dol. Przeszkoda tylko drzewo albo naprawde pionowa sciana.
     */
    private void moveFree(World world, float dx, float dz) {
        if (dx == 0f && dz == 0f) return;
        float nx = x + dx, nz = z + dz;
        if (world.hitsTree(nx, nz, RADIUS)) return;
        float rise = world.groundHeight(nx, nz, y) - y;
        float run = (float) Math.sqrt(dx * dx + dz * dz);
        if (rise > 0.05f && (!onGround || rise > run * CLIMB_MAX_SLOPE + 0.05f)) return;
        x = nx;
        z = nz;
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
