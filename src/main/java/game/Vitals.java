package game;

/**
 * Parametry zyciowe wspinacza: wytrzymalosc, tlen, temperatura ciala, nawodnienie, kalorie.
 * Wszystko jest liczone z wysokosci, aktywnosci i pogody - to rdzen symulacji przetrwania.
 */
public class Vitals {

    public enum Activity { REST, WALK, SPRINT, CLIMB, DESCEND, SLIDE, AIR }

    public static final float CAL_MAX = 3000f;
    public static final float NORMAL_TEMP = 36.6f;

    private float stamina = 100f;
    private float oxygen = 95f;
    private float bodyTemp = NORMAL_TEMP;
    private float hydration = 100f;
    private float calories = 2400f;
    private float acclimatization = 0f;     // 0..1, powolne przyzwyczajanie do wysokosci
    private float arms = 100f;              // wytrzymalosc rak (0.2.3) - osobna od wytrzymalosci nog/ogolnej
    private boolean armsSpent;              // rece "odmowily" - wracaja do pracy dopiero po odpoczynku (>= 25)
    private float effortMul = 1f;           // mnoznik wysilku podloza (SurfaceType.effortMul), ustawia Player

    // --- 0.3.1: aklimatyzacja i choroba wysokosciowa
    public enum Sickness { NONE, MILD, MODERATE, HAPE, HACE }

    public static final float ACCLIM_BASE_M = 2800f;     // wysokosc, do ktorej organizm jest przyzwyczajony na starcie
    private float acclimAlt = ACCLIM_BASE_M;             // metry: do jakiej wysokosci jestes zaaklimatyzowany
    private float ams;                                   // 0..100: nasilenie choroby (ukryte pod lekami)
    private float dexTimer, diamoxTimer;                 // s: dzialanie deksametazonu / diamoxu
    private float suppO2;                                // 0..1: tlen z butli (ustawia Expedition)
    private float coldMul = 1f;                          // mnoznik utraty ciepla (odziez)
    private float loadMul = 1f;                          // mnoznik wysilku (obciazenie plecaka)
    private float severeTimer;                           // s w ciezkiej fazie (HAPE/HACE)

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
    public float getAcclimAlt() { return acclimAlt; }
    public float getAms() { return ams; }
    public float getDexTimer() { return dexTimer; }
    public float getDiamoxTimer() { return diamoxTimer; }
    public float getSuppO2() { return suppO2; }

    public void setSuppO2(float v) { suppO2 = clamp(v, 0f, 1f); }
    public void setColdMul(float m) { coldMul = clamp(m, 0.4f, 1.8f); }
    public void setLoadMul(float m) { loadMul = clamp(m, 1f, 2f); }

    /** Odczuwalne objawy 0..100 (deksametazon je maskuje, ale nie leczy). */
    public float symptoms() { return clamp(ams - (dexTimer > 0f ? 25f : 0f), 0f, 100f); }

    private float lastAlt = 3000f;

    public Sickness sickness() {
        float sym = symptoms();
        if (sym < 15f) return Sickness.NONE;
        if (sym < 40f) return Sickness.MILD;
        if (sym < 65f) return Sickness.MODERATE;
        return lastAlt >= 5500f ? Sickness.HACE : Sickness.HAPE;
    }

    /** Ogolna kondycja 0..100 (pasek "Kondycja" w ekwipunku): choroba, wychlodzenie, niedotlenienie. */
    public float condition() {
        return clamp(100f - symptoms() * 0.8f - 40f * cold() - 30f * hypoxia(), 0f, 100f);
    }

    public void takeDexamethasone() { dexTimer = 240f; ams = Math.max(0f, ams - 12f); }
    public void takeDiamox() { diamoxTimer = 300f; }
    public void firstAid() {
        stamina = clamp(stamina + 20f, 0f, 100f);
        arms = clamp(arms + 20f, 0f, 100f);
        ams = Math.max(0f, ams - 8f);
        bodyTemp = Math.min(NORMAL_TEMP, bodyTemp + 0.4f);
    }

    public boolean needsDrink() { return hydration <= 97f; }
    public boolean needsFood() { return calories <= CAL_MAX - 250f; }
    public void drinkSip() { hydration = Math.min(100f, hydration + 22f); }
    public void eatFood(float kcal, float stam) {
        calories = Math.min(CAL_MAX, calories + kcal);
        stamina = Math.min(100f, stamina + stam);
    }
    public void warmBy(float dT) { bodyTemp = Math.min(NORMAL_TEMP + 0.4f, bodyTemp + dT); }
    public boolean isExhausted() { return exhausted; }

    // ------------------------------------------------------------ rece (0.2.3)

    public float getArms() { return arms; }

    /** Maksymalna wytrzymalosc rak: zalezy od tlenu, zimna, nawodnienia i jedzenia. */
    public float getArmsMax() {
        float m = 100f * (0.35f + 0.65f * clamp((oxygen - 25f) / 60f, 0f, 1f));
        if (bodyTemp < 35.5f) m *= 0.85f;
        if (hydration < 15f) m *= 0.85f;
        if (getCaloriesPct() < 8f) m *= 0.8f;
        return m;
    }

    /** Rece sa wyczerpane: nie da sie trzymac chwytow ani hamowac, dopoki nie odpoczna. */
    public boolean isArmsExhausted() { return armsSpent; }

    /** 0..1 - jak dobrze organizm regeneruje sie (tlen, nawodnienie, jedzenie). */
    public float oxyFactor() {
        float oxy = 0.25f + 0.75f * clamp((oxygen - 20f) / 70f, 0f, 1f);
        float penalty = (hydration > 20f ? 1f : 0.5f) * (getCaloriesPct() > 10f ? 1f : 0.5f);
        return oxy * penalty;
    }

    /** Zuzycie i regeneracja rak na sekunde (wywoluje Player/ClimbingSystem co klatke). */
    public void updateArms(float dt, float drainPerSec, float regenPerSec) {
        arms += (regenPerSec * oxyFactor() - drainPerSec) * dt;
        float max = getArmsMax();
        if (arms > max) arms = Math.max(max, arms - 5f * dt);
        arms = clamp(arms, 0f, 100f);
        if (arms <= 0f) armsSpent = true;
        else if (armsSpent && arms >= 25f) armsSpent = false;
    }

    public void spendArms(float amount) {
        arms = clamp(arms - amount, 0f, 100f);
        if (arms <= 0f) armsSpent = true;
    }

    public void setEffortMul(float m) { effortMul = clamp(m, 0.5f, 2f); }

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
        m *= 1f - 0.006f * symptoms();                              // choroba wysokosciowa obniza wydolnosc
        return m;
    }

    /** 0..1 - sila objawow niedotlenienia (ciemniejszy obraz, chwiejnosc); HACE = splatanie. */
    public float hypoxia() {
        float h = clamp((55f - oxygen) / 35f, 0f, 1f);
        float sym = symptoms() / 100f;
        Sickness st = sickness();
        return Math.max(h, st == Sickness.HACE ? sym * 0.9f : (st == Sickness.NONE ? 0f : sym * 0.35f));
    }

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
            case DESCEND: exertion = 0.5f; break;
            case SLIDE:  exertion = 0.6f; break;
            case WALK:   exertion = 0.35f; break;
            case AIR:    exertion = 0.2f; break;
            default:     exertion = 0f;
        }

        final float em = effortMul * loadMul;

        // --- aklimatyzacja i choroba wysokosciowa (0.3.1)
        lastAlt = altM;
        float effAlt = altM - 1800f * suppO2;                       // tlen z butli = "nizsza" wysokosc
        boolean resting = act == Activity.REST || sheltered;
        if (altM >= ACCLIM_BASE_M) {
            float target = Math.min(altM, 6900f);
            if (target > acclimAlt) {
                float rate = 0.9f * (resting ? 2.5f : 1f) * (diamoxTimer > 0f ? 1.8f : 1f) * (ams > 40f ? 0.5f : 1f);
                acclimAlt += Math.min(target - acclimAlt, rate * dt);
            } else if (altM < acclimAlt - 800f) {
                acclimAlt = Math.max(ACCLIM_BASE_M, acclimAlt - 0.05f * dt);   // powolna utrata po dlugim pobycie nisko
            }
        }
        acclimatization = clamp((acclimAlt - ACCLIM_BASE_M) / (6900f - ACCLIM_BASE_M), 0f, 1f);
        if (dexTimer > 0f) dexTimer -= dt;
        if (diamoxTimer > 0f) diamoxTimer -= dt;
        float stress = effAlt - acclimAlt - 650f;                  // ile ponad tolerancje organizmu
        if (stress > 0f) {
            float grow = clamp(stress / 700f, 0f, 3f) * 0.30f * (1f + 0.6f * exertion);
            if (dexTimer > 0f) grow *= 0.25f;
            ams = Math.min(100f, ams + grow * dt);
        } else {
            float rec = 0.35f * (resting ? 2f : 1f) * (stress < -500f ? 2f : 1f);
            ams = Math.max(0f, ams - rec * dt);
        }
        Sickness sick = sickness();
        if (sick == Sickness.HAPE || sick == Sickness.HACE) severeTimer += dt;
        else severeTimer = Math.max(0f, severeTimer - 2f * dt);

        // --- tlen: rownowaga zalezna od cisnienia (wysokosci) i wysilku
        float avail = (float) Math.exp(-altM / 7600.0);
        float ref = (float) Math.exp(-3500.0 / 7600.0);
        float eq = 100f * (float) Math.pow(Math.min(1.1f, avail / ref), 1.7f) * 0.97f;
        eq += acclimatization * 12f;
        eq += suppO2 * 35f;                                         // tlen z butli (0.3.1)
        eq -= exertion * 8f;
        eq -= symptoms() * (sick == Sickness.HAPE ? 0.22f : 0.08f);  // obrzek pluc obniza saturacje
        eq = clamp(eq, 0f, 100f);
        oxygen += (eq - oxygen) * Math.min(1f, dt * 0.35f);

        // --- wytrzymalosc
        float oxyFactor = 0.25f + 0.75f * clamp((oxygen - 20f) / 70f, 0f, 1f);
        float penalty = (hydration > 20f ? 1f : 0.5f) * (getCaloriesPct() > 10f ? 1f : 0.5f);
        float max = getStaminaMax();
        switch (act) {
            case REST:   stamina += 14f * oxyFactor * penalty * dt; break;
            case WALK:   stamina += 5f * oxyFactor * penalty / em * dt; break;
            case SPRINT: stamina -= 6f * em * dt; break;
            case DESCEND: stamina -= 0.6f * em * dt; break;
            case CLIMB: {
                // podmuchy wiatru utrudniaja trzymanie sie sciany: dodatkowy koszt wytrzymalosci
                float windDrain = clamp((w.getWindSpeedMs() - 10f) / 25f, 0f, 1f) * 1.8f;
                // 0.2.3: ciezar pracy przejely rece (updateArms), nogi dostaja mniej
                stamina -= (0.9f + slope * 1.2f + windDrain * 0.6f) * em * dt;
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
        if (loss > 0f) loss *= coldMul;                             // odziez (0.3.1)
        float dT = heatGen - loss;
        if (bodyTemp > 37.2f) dT -= 0.0015f;                        // pocenie sie
        bodyTemp = clamp(bodyTemp + dT * dt, 25f, 41f);

        // --- nawodnienie i kalorie
        float high = clamp((altM - 3500f) / 5500f, 0f, 1f);
        float hDrain = 0.020f + 0.040f * exertion + 0.010f * high + (bodyTemp > 37.2f ? 0.03f : 0f);
        if (sick == Sickness.MODERATE || sick == Sickness.HAPE || sick == Sickness.HACE) hDrain *= 1.25f;   // nudnosci
        hydration = clamp(hydration - hDrain * dt, 0f, 100f);
        float cDrain = 0.45f + 1.5f * exertion + (bodyTemp < 35.8f ? 0.5f : 0f);
        calories = clamp(calories - cDrain * dt, 0f, CAL_MAX);

        // --- stany krytyczne
        boolean crit = false;
        if (severeTimer > 20f) { crit = true; critReason = "Choroba wysokościowa"; }
        else if (oxygen < 18f) { crit = true; critReason = "Niedotlenienie"; }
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
        arms = 70f;
        armsSpent = false;
        oxygen = 92f;
        bodyTemp = 36.0f;
        hydration = Math.max(hydration, 60f);
        calories = Math.max(calories, 1500f);
        ams = Math.min(ams, 30f);
        severeTimer = 0f;
    }

    // ------------------------------------------------------------ zapis

    public void load(float stamina, float oxygen, float temp, float hydration, float calories,
                     float acclim, int sips, int food) {
        load(stamina, oxygen, temp, hydration, calories, acclim, sips, food, 100f);
    }

    public void load(float stamina, float oxygen, float temp, float hydration, float calories,
                     float acclim, int sips, int food, float arms) {
        this.arms = clamp(arms, 0f, 100f);
        this.armsSpent = this.arms <= 0f;
        this.stamina = stamina;
        this.oxygen = oxygen;
        this.bodyTemp = temp;
        this.hydration = hydration;
        this.calories = calories;
        this.acclimatization = acclim;
        this.acclimAlt = ACCLIM_BASE_M + clamp(acclim, 0f, 1f) * (6900f - ACCLIM_BASE_M);
        this.ams = 0f;
        this.waterSips = sips;
        this.foodBars = food;
        this.exhausted = stamina <= 0f;
        this.critTimer = 0f;
        this.collapsed = false;
    }

    public void loadSickness(float acclimAlt, float ams) {
        this.acclimAlt = clamp(acclimAlt, ACCLIM_BASE_M, 6900f);
        this.ams = clamp(ams, 0f, 100f);
        this.acclimatization = clamp((this.acclimAlt - ACCLIM_BASE_M) / (6900f - ACCLIM_BASE_M), 0f, 1f);
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
