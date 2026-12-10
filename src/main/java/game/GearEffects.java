package game;

/**
 * Wypadkowy wplyw zalozonego sprzetu na istniejace systemy (SlipSystem, ClimbingSystem, Vitals, Player).
 * Pelny zestaw startowy daje DOKLADNIE dotychczasowa fizyke (mnozniki = 1); brak lub zniszczenie sprzetu je pogarsza.
 * Obiekt jest przeliczany raz na klatke przez {@link Expedition}.
 */
public final class GearEffects {
    public static final GearEffects NEUTRAL = new GearEffects();

    public float insulation = 0.59f;     // 0..1 (zestaw startowy ~0.59)
    public boolean harness = true;
    public boolean axe = true;
    public float axeQ = 1f;              // 0..1 jakosc czekana (zuzycie)
    public float cramponsQ = 1f;         // 0..1 (0 = brak lub zniszczone)
    public float brakingMul = 1f;        // wlasciwosc brakingMultiplier czekana
    public float impactMul = 1f;         // kask < 1
    public float loadKg;                 // masa plecaka + polowa masy odziezy
    public float loadRatio;              // 0..1.3 wzgledem udzwigu

    /** Mnoznik progu poslizgu (SlipSystem) dla podloza: raki pomagaja na lodzie i twardym sniegu. */
    public float slipSlopeMul(SurfaceType s) {
        float q = cramponsQ;
        switch (s) {
            case ICE:        return 0.70f + 0.30f * q;
            case HARD_SNOW:  return 0.88f + 0.12f * q;
            default:         return 1f;
        }
    }

    /** Mnoznik skutecznosci hamowania (czekan). */
    public float arrestMul() {
        return axe ? (0.55f + 0.45f * axeQ) * brakingMul : 0.35f;
    }

    /** Mnoznik maksymalnego nachylenia wspinaczki: czekan i raki. */
    public float climbMul(SurfaceType s) {
        float m = 1f;
        if (!axe) m *= 0.85f;
        if (s == SurfaceType.ICE || s == SurfaceType.HARD_SNOW) m *= 0.78f + 0.22f * cramponsQ;
        return m;
    }

    /** Mnoznik utraty ciepla (Vitals). 1.0 = dotychczasowa wartosc przy zestawie startowym. */
    public float coldMul() {
        return Math.max(0.55f, Math.min(1.5f, 1f - 0.9f * (insulation - 0.59f)));
    }

    /** Mnoznik predkosci marszu z obciazenia. */
    public float loadSpeed() {
        return 1f - 0.22f * Math.min(1.2f, Math.max(0f, loadRatio - 0.15f));
    }

    /** Mnoznik wysilku z obciazenia. */
    public float loadEffort() {
        return 1f + 0.45f * Math.min(1.2f, Math.max(0f, loadRatio - 0.15f));
    }
}
