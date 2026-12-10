package game.items;

/** Rodzaj "ladunku" przedmiotu: czym jest drugi licznik stosu (tlen, woda, paliwo, metry liny). */
public enum ChargeType {
    NONE, OXYGEN, WATER, FUEL, ROPE;

    public static ChargeType parse(String s) {
        if (s == null) return null;
        for (ChargeType c : values()) if (c.name().equalsIgnoreCase(s)) return c;
        return null;
    }
}
