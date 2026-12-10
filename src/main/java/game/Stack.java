package game;

import game.items.ChargeType;
import game.items.ItemType;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Stos przedmiotow w slocie (0.3.2): typ, liczba, unikalny identyfikator instancji, wytrzymalosc
 * ({@code durability}, sprzet) i ladunek ({@code charge}: tlen / woda / paliwo / metry liny).
 * Konstruktor 3-argumentowy przyjmuje "glowny licznik": dla przedmiotow z ladunkiem to ladunek,
 * dla pozostalych wytrzymalosc.
 */
public final class Stack {
    private static final AtomicLong NEXT_UID = new AtomicLong(1);

    public final ItemType type;
    public int count;
    public float charge;
    public float durability;
    /** Unikalny w obrebie zapisu numer instancji (nowy przy podziale stosu). */
    public long uid;

    public Stack(ItemType type, int count, float meter) {
        this.type = type;
        this.count = count;
        this.uid = NEXT_UID.getAndIncrement();
        if (type.chargeType != ChargeType.NONE) {
            charge = clamp(meter, type.maxCharge);
            durability = type.maxDurability;
        } else {
            charge = 0f;
            durability = clamp(meter, type.maxDurability);
        }
    }

    public Stack(ItemType type, int count, float charge, float durability) {
        this.type = type;
        this.count = count;
        this.uid = NEXT_UID.getAndIncrement();
        this.charge = clamp(charge, type.maxCharge);
        this.durability = clamp(durability, type.maxDurability);
    }

    private static float clamp(float v, float max) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        return Math.max(0f, Math.min(max, v));
    }

    public static Stack of(ItemType t, int count) {
        return new Stack(t, count, t.chargeType != ChargeType.NONE ? t.maxCharge : t.maxDurability);
    }

    /** Wartosc glownego licznika (ladunek albo wytrzymalosc). */
    public float meter() { return type.chargeType != ChargeType.NONE ? charge : durability; }

    public void setMeter(float v) {
        if (type.chargeType != ChargeType.NONE) charge = clamp(v, type.maxCharge);
        else durability = clamp(v, type.maxDurability);
    }

    public float meterMax() { return type.chargeType != ChargeType.NONE ? type.maxCharge : type.maxDurability; }

    /** Ulamek glownego licznika 0..1 (1 dla przedmiotow bez licznika). */
    public float charge01() {
        float m = meterMax();
        return m > 0f ? meter() / m : 1f;
    }

    /** Ulamek wytrzymalosci 0..1 (1, gdy przedmiot sie nie zuzywa). */
    public float durability01() {
        return type.maxDurability > 0f ? durability / type.maxDurability : 1f;
    }

    /** Masa stosu w kg; butelka z woda i paliwo ciazy proporcjonalnie do zawartosci. */
    public float weight() {
        return type.weight * count + type.chargeWeightKg * charge;
    }

    /** Zniszczony: sprzet z wytrzymaloscia, ktory sie wyczerpal. */
    public boolean broken() {
        return type.maxDurability > 0f && durability <= 0f;
    }

    /** Kopia z TYM SAMYM uid (do zapisu/podgladu; nie wkladac obok oryginalu do ekwipunku). */
    public Stack copy() {
        Stack s = new Stack(type, count, charge, durability);
        s.uid = uid;
        return s;
    }

    /** Odrywa {@code n} sztuk do nowego stosu (nowy uid). Zwraca null, gdy n poza zakresem. */
    public Stack splitOff(int n) {
        if (n <= 0 || n >= count) return null;
        count -= n;
        return new Stack(type, n, charge, durability);
    }

    /** Naprawia nieprawidlowe wartosci (NaN, ujemne, ponad limit). Zwraca true, gdy cos zmieniono. */
    public boolean sanitize() {
        boolean ch = false;
        if (type.isMissing()) {          // definicja moda niedostepna: nie przycinamy wartosci, zeby nic nie zginelo
            if (count < 1) { count = 1; ch = true; }
            if (Float.isNaN(charge) || charge < 0f) { charge = 0f; ch = true; }
            if (Float.isNaN(durability) || durability < 0f) { durability = 0f; ch = true; }
            return ch;
        }
        int max = Math.max(1, type.stackMax);
        if (count < 1) { count = 1; ch = true; }
        if (count > max) { count = max; ch = true; }
        float c = clamp(charge, type.maxCharge), d = clamp(durability, type.maxDurability);
        if (c != charge || d != durability) { charge = c; durability = d; ch = true; }
        return ch;
    }

    /** Rezerwuje numery instancji do wartosci {@code min} (po wczytaniu zapisu). */
    public static void reserveUids(long min) {
        long cur;
        while ((cur = NEXT_UID.get()) <= min && !NEXT_UID.compareAndSet(cur, min + 1)) { /* ponow */ }
    }

    public static long nextUid() { return NEXT_UID.get(); }
}
