package game;

/**
 * Rodzaj podloza pod stopami i dloniami (0.2.3). Kazdy ma inne wlasciwosci fizyczne,
 * wiec ten sam stok wspina sie i schodzi zupelnie inaczej:
 *
 *  - SWIEZY SNIEG: duzo tarcia, ale zapada sie i nie trzyma chwytow; amortyzuje upadki,
 *    wolniejszy marsz i wiekszy wysilek. Nie da sie nim wejsc na bardzo strome zbocze.
 *  - TWARDY SNIEG (zbity wiatrem): najlepsza przyczepnosc, trwale chwyty, dobre hamowanie
 *    czekanem; twardy przy upadku.
 *  - LOD: slisko - poslizg zaczyna sie juz na lagodnych stokach, prawie nie da sie wyhamowac,
 *    chwyty sa kruche; bardzo twardy przy upadku, utrudnia utrzymanie rownowagi.
 *  - DRABINA: pomost mostu z drabin (nie jest generowany w terenie, wybierany przez Player).
 *
 * Nachylenia podawane sa jako tangens kata (jak w calym kodzie gry): 1.0 = 45 stopni.
 */
public enum SurfaceType {
    //           etykieta          kolor     przyczep. prog   tarcie hamow. chwyty maxKlim pred.  wysilek uderz. rownow. kruchosc
    FRESH_SNOW("Świeży śnieg",   0xFFE6F0FF, 0.55f, 1.15f, 0.34f, 0.55f, 0.35f, 1.60f, 0.88f, 1.20f, 0.55f, 0.85f, 0.12f),
    GROUND("Grunt",              0xFFB5A27A, 0.95f, 1.25f, 0.30f, 0.45f, 0.60f, 2.20f, 1.05f, 0.95f, 1.00f, 1.00f, 0.03f),
    HARD_SNOW("Twardy śnieg",    0xFFA8C4EC, 0.90f, 1.00f, 0.21f, 0.95f, 0.85f, 2.60f, 1.00f, 1.00f, 0.90f, 1.00f, 0.02f),
    ICE("Lód",                   0xFF5CC8FF, 0.25f, 0.45f, 0.06f, 0.25f, 0.55f, 2.30f, 0.92f, 1.10f, 1.10f, 0.60f, 0.12f),
    LADDER("Drabina",            0xFFC8CCD2, 0.60f, 0.80f, 0.15f, 0.00f, 0.90f, 1.00f, 0.95f, 1.00f, 1.00f, 0.90f, 0.00f);

    /** Nazwa w HUD. */
    public final String label;
    /** Kolor etykiety w HUD (ARGB). */
    public final int uiColor;
    /** Przyczepnosc 0..1: ogolna zdolnosc podloza do utrzymania stopy. */
    public final float traction;
    /** Nachylenie (tan), powyzej ktorego marsz zaczyna sie slizgac. */
    public final float slipSlope;
    /** Wspolczynnik tarcia kinetycznego podczas zsuwu (mniej = szybszy zsuw). */
    public final float slideFriction;
    /** Skutecznosc hamowania czekanem / rekoma (self-arrest) 0..1. */
    public final float arrest;
    /** Przecietna jakosc chwytow 0..1 (mnoznik dla losowych chwytow w terenie). */
    public final float holdQuality;
    /** Maksymalne nachylenie (tan) mozliwe do pokonania wspinaczka. */
    public final float maxClimbSlope;
    /** Mnoznik predkosci marszu. */
    public final float speedMul;
    /** Mnoznik wysilku (zuzycie sil). */
    public final float effortMul;
    /** Mnoznik obrazen przy upadku (miekki snieg &lt; 1, lod &gt; 1). */
    public final float impactMul;
    /** Mnoznik stabilnosci rownowagi. */
    public final float balanceMul;
    /** Prawdopodobienstwo kruszenia sie chwytu (snieg osypuje sie, lod peka). */
    public final float brittle;

    SurfaceType(String label, int uiColor, float traction, float slipSlope, float slideFriction, float arrest,
                float holdQuality, float maxClimbSlope, float speedMul, float effortMul, float impactMul,
                float balanceMul, float brittle) {
        this.label = label;
        this.uiColor = uiColor;
        this.traction = traction;
        this.slipSlope = slipSlope;
        this.slideFriction = slideFriction;
        this.arrest = arrest;
        this.holdQuality = holdQuality;
        this.maxClimbSlope = maxClimbSlope;
        this.speedMul = speedMul;
        this.effortMul = effortMul;
        this.impactMul = impactMul;
        this.balanceMul = balanceMul;
        this.brittle = brittle;
    }

    /** Czy to podloze z terenu (a nie z rekwizytu). */
    public boolean isNatural() { return this != LADDER; }
}
