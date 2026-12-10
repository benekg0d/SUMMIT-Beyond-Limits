package game;

/** Glaz / blok skalny wystajacy ze sniegu (0.3.0). Deterministyczny: wynik {@link WorldGenerator#rockInCell}. */
public final class Rock {
    public final float x, z, y, radius;
    public final int seed;
    /** Kolor 0..1: 0 = ciemny gnejs/lupek, 1 = jasny granit; wyzej wiecej sniegu na wierzchu. */
    public final float tone;

    Rock(float x, float z, float y, float radius, int seed, float tone) {
        this.x = x;
        this.z = z;
        this.y = y;
        this.radius = radius;
        this.seed = seed;
        this.tone = tone;
    }
}
