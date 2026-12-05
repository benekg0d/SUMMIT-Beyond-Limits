package game;

/** Opis jednego drzewa (deterministyczny - wynika tylko z ziarna swiata i komorki siatki). */
public final class Tree {
    public static final int PINE = 0;
    public static final int BROADLEAF = 1;

    public final float x, z, groundY, height, trunkRadius;
    public final int kind;
    public final int seed;

    public Tree(float x, float z, float groundY, float height, float trunkRadius, int kind, int seed) {
        this.x = x;
        this.z = z;
        this.groundY = groundY;
        this.height = height;
        this.trunkRadius = trunkRadius;
        this.kind = kind;
        this.seed = seed;
    }
}
