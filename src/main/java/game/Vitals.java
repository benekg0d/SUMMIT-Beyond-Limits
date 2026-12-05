package game;

/**
 * Parametry zyciowe wspinacza: wytrzymalosc, tlen, temperatura ciala, nawodnienie, kalorie.
 * Wszystko jest liczone z wysokosci, aktywnosci i pogody - to rdzen symulacji przetrwania.
 */
public class Vitals {

    public enum Activity { REST, WALK, SPRINT, CLIMB, AIR }

    public static final float CAL_MAX = 3000f;
    public static final float NORMAL_TEMP = 36.6f;

    private float stamina = 100f;
    private float oxygen = 95f;
    private float bodyTemp = NORMAL_TEMP;
    private float hydration = 100f;
    private float calories = 2400f;
    private float acclimatization = 0f;     // 0..1, powolne przyzwyczajanie do wysokosci

    private boolean exhausted;
    private float critTimer;
    private String critReason = "";
    private boolean collapsed;

    private int waterSips = 5;
    private int foodBars = 3;
    public static final int MAX_SIPS = 5;
    public static final int MAX_FOOD = 3;

    // ------------------------------------------------------------ gettery

    public float getStamina() { return stamina; }
    public float getOxygen() { return oxygen; }
    public float getBodyTemp() { return bodyTemp; }
    public float getHydration() { return hydration; }
    public float getCalories() { return calories; }
    public float getCaloriesPct() { return calories / CAL_MAX * 100f; }
    public float getAcclimatization() { return acclimatization; }
    public boolean isExhausted() { return exhausted; }
    public boolean isCollapsed() { return collapsed; }
    public String getCollapseReason() { return critReason; }
    public float getCritical() { return Math.min(1f, critTimer / 8f); }
    public int getWaterSips() { return waterSips; }
    public int getFoodBars() { return foodBars; }

    /** Maksymalna wytrzymalosc zalezna od tlenu, nawodnienia, jedzenia i wychlodzenia. */
    public float getStaminaMax() {
        float m = 100f * (0.30f + 0.70f * clamp((oxygen - 25f) / 60f, 0f, 1f));
        if (hydration < 15f) m *= 0.8f;
        if (getCaloriesPct() < 8f) m *= 0.7f;
        if (bodyTemp < 35f) m *= 0.8f;
        return m;
    }

    /** 0..1 - sila objawow niedotlenienia (ciemniejszy obraz, chwiejnosc). */
    public float hypoxia() { return clamp((55f - oxygen) / 35f, 0f, 1f); }

    /** 0..1 - sila wychlodzenia (szron, dreszcze). */
    public float cold() { return clamp((36.0f - bodyTemp) / 4.5f, 0f, 1f); }

    /** 0..1 - zmeczenie (ciezki oddech). */
    public float fatigue() { return clamp(1f - stamina / 60f, 0f, 1f); }

    public boolean canSprint() { return !exhausted && stamina > 3f; }

    public boolean canClimb() { return !exhausted && stamina > 0f; }

    // ------------------------------------------------------------ symulacja

    public void update(float dt, float altM, Activity act, float slope, Weather w, boolean sheltered) {
        float exertion;
        switch (act) {
            case SPRINT: exertion = 1.0f; break;
            case CLIMB:  exertion = 0.8f; break;
            case WALK:   exertion = 0.35f; break;
            case AIR:    exertion = 0.2f; break;
            default:     exertion = 0f;
        }

        // --- aklimatyzacja
        if (altM > 4200f) acclimatization = Math.min(1f, acclimatization + dt / 1800f);
        else acclimatization = Math.max(0f, acclimatization - dt / 7200f);

        // --- tlen: rownowaga zalezna od cisnienia (wysokosci) i wysilku
        float avail = (float) Math.exp(-altM / 7600.0);
        float ref = (float) Math.exp(-3500.0 / 7600.0);
        float eq = 100f * (float) Math.pow(Math.min(1.1f, avail / ref), 1.7f) * 0.97f;
        eq += acclimatization * 12f;
        eq -= exertion * 8f;
        eq = clamp(eq, 0f, 100f);
        oxygen += (eq - oxygen) * Math.min(1f, dt * 0.35f);

        // --- wytrzymalosc
        float oxyFactor = 0.25f + 0.75f * clamp((oxygen - 20f) / 70f, 0f, 1f);
        float penalty = (hydration > 20f ? 1f : 0.5f) * (getCaloriesPct() > 10f ? 1f : 0.5f);
        float max = getStaminaMax();
        switch (act) {
            case REST:   stamina += 14f * oxyFactor * penalty * dt; break;
            case WALK:   stamina += 5f * oxyFactor * penalty * dt; break;
            case SPRINT: stamina -= 6f * dt; break;
            case CLIMB: {
                // podmuchy wiatru utrudniaja trzymanie sie sciany: dodatkowy koszt wytrzymalosci
                float windDrain = clamp((w.getWindSpeedMs() - 10f) / 25f, 0f, 1f) * 1.8f;
                stamina -= (1.5f + slope * 2.0f + windDrain) * dt;
                break;
            }
            default: break;
        }
        if (stamina > max) stamina = Math.max(max, stamina - 5f * dt);
        stamina = clamp(stamina, 0f, 100f);
        if (stamina <= 0f) exhausted = true;
        else if (exhausted && stamina >= 20f) exhausted = false;

        // --- temperatura ciala
        float teff = sheltered ? 12f : w.feelsLikeC(altM);
        float heatGen = 0.0010f + 0.0035f * exertion;
        if (bodyTemp < 35.8f) heatGen += 0.0015f;                   // dreszcze
        if (getCaloriesPct() < 3f) heatGen *= 0.5f;
        float loss = clamp(0.00018f * (20f - teff), -0.002f, 0.02f);
        float dT = heatGen - loss;
        if (bodyTemp > 37.2f) dT -= 0.0015f;                        // pocenie sie
        bodyTemp = clamp(bodyTemp + dT * dt, 25f, 41f);

        // --- nawodnienie i kalorie
        float high = clamp((altM - 3500f) / 5500f, 0f, 1f);
        float hDrain = 0.020f + 0.040f * exertion + 0.010f * high + (bodyTemp > 37.2f ? 0.03f : 0f);
        hydration = clamp(hydration - hDrain * dt, 0f, 100f);
        float cDrain = 0.45f + 1.5f * exertion + (bodyTemp < 35.8f ? 0.5f : 0f);
        calories = clamp(calories - cDrain * dt, 0f, CAL_MAX);

        // --- stany krytyczne
        boolean crit = false;
        if (oxygen < 18f) { crit = true; critReason = "Niedotlenienie"; }
        else if (bodyTemp < 30f) { crit = true; critReason = "Hipotermia"; }
        else if (hydration <= 0f) { crit = true; critReason = "Odwodnienie"; }
        else if (calories <= 0f) { crit = true; critReason = "Wyczerpanie energii"; }
        if (crit) critTimer += dt;
        else critTimer = Math.max(0f, critTimer - dt * 2f);
        if (critTimer > 8f) collapsed = true;
    }

    // ------------------------------------------------------------ akcje

    public void spend(float amount) {
        stamina = clamp(stamina - amount, 0f, 100f);
        if (stamina <= 0f) exhausted = true;
    }

    public boolean drink() {
        if (waterSips <= 0 || hydration > 97f) return false;
        waterSips--;
        hydration = Math.min(100f, hydration + 22f);
        return true;
    }

    public boolean eat() {
        if (foodBars <= 0 || calories > CAL_MAX - 300f) return false;
        foodBars--;
        calories = Math.min(CAL_MAX, calories + 450f);
        stamina = Math.min(100f, stamina + 10f);
        return true;
    }

    public boolean restock() {
        boolean changed = waterSips < MAX_SIPS || foodBars < MAX_FOOD;
        waterSips = MAX_SIPS;
        foodBars = MAX_FOOD;
        return changed;
    }

    /** Po zemdleniu: gracz wraca do obozu, czesciowo odzyskawszy sily. */
    public void recoverAfterCollapse() {
        collapsed = false;
        critTimer = 0f;
        exhausted = false;
        stamina = 60f;
        oxygen = 92f;
        bodyTemp = 36.0f;
        hydration = Math.max(hydration, 60f);
        calories = Math.max(calories, 1500f);
        restock();
    }

    // ------------------------------------------------------------ zapis

    public void load(float stamina, float oxygen, float temp, float hydration, float calories,
                     float acclim, int sips, int food) {
        this.stamina = stamina;
        this.oxygen = oxygen;
        this.bodyTemp = temp;
        this.hydration = hydration;
        this.calories = calories;
        this.acclimatization = acclim;
        this.waterSips = sips;
        this.foodBars = food;
        this.exhausted = stamina <= 0f;
        this.critTimer = 0f;
        this.collapsed = false;
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
