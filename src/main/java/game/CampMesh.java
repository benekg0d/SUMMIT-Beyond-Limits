package game;

/**
 * Geometria obozowisk, wiosek i glazow (0.3.0): namioty-kopuly, domy z kolorowymi dachami (jak lodge w Khumbu),
 * namiot messy, czorten i glazy. Low poly, bez animacji. Wyglad (kolory, rozmiary, obroty) wynika z ziarna.
 */
public final class CampMesh {

    private CampMesh() {}

    private static final float[][] ROOF = {
        {0.20f, 0.40f, 0.78f}, {0.76f, 0.22f, 0.18f}, {0.22f, 0.56f, 0.30f},
        {0.72f, 0.46f, 0.20f}, {0.28f, 0.56f, 0.72f}, {0.80f, 0.74f, 0.26f}
    };
    private static final float[][] TENT = {
        {0.95f, 0.62f, 0.12f}, {0.90f, 0.22f, 0.18f}, {0.16f, 0.50f, 0.85f},
        {0.95f, 0.85f, 0.20f}, {0.25f, 0.65f, 0.38f}, {0.85f, 0.85f, 0.90f}
    };

    public static void structure(MeshBuilder mb, WorldGenerator gen, EverestRegion.Structure s) {
        float y = gen.groundHeight(s.x, s.z);
        float fx = (float) Math.cos(s.rot), fz = (float) Math.sin(s.rot);
        switch (s.type) {
            case EverestRegion.Structure.HOUSE: {
                float hl = s.size * 0.5f + 0.3f, hw = hl * 0.72f, wall = 1.5f + 0.07f * s.variant;
                mb.box(s.x, y + wall * 0.5f - 0.1f, s.z, fx, fz, hl, hw, wall * 0.5f + 0.1f, 0.62f, 0.58f, 0.52f);
                float[] c = ROOF[s.variant % ROOF.length];
                mb.cone(s.x, y + wall, s.z, (float) Math.hypot(hl, hw) * 1.16f, 1.15f, 4, c[0], c[1], c[2], s.rot + 0.7854f);
                mb.box(s.x + fx * (hl + 0.02f), y + 0.55f, s.z + fz * (hl + 0.02f), fx, fz, 0.04f, 0.32f, 0.55f, 0.22f, 0.16f, 0.12f);
                break;
            }
            case EverestRegion.Structure.MESS: {
                mb.box(s.x, y + 0.9f, s.z, fx, fz, 2.6f, 1.6f, 0.95f, 0.88f, 0.88f, 0.84f);
                mb.box(s.x, y + 1.95f, s.z, fx, fz, 2.6f, 0.5f, 0.12f, 0.82f, 0.30f, 0.16f);
                break;
            }
            case EverestRegion.Structure.CHORTEN: {
                mb.box(s.x, y + 0.3f, s.z, 1f, 0f, 0.7f, 0.7f, 0.3f, 0.90f, 0.88f, 0.84f);
                mb.cone(s.x, y + 0.6f, s.z, 0.55f, 1.2f, 6, 0.95f, 0.94f, 0.90f, 0f);
                mb.cone(s.x, y + 1.8f, s.z, 0.18f, 0.5f, 5, 0.90f, 0.72f, 0.15f, 0f);
                break;
            }
            case EverestRegion.Structure.ITEM: {
                // przedmiot upuszczony w terenie: skrzynka w kolorze przedmiotu (kolor ARGB w polu seed) z jasnym wiekiem
                float cr = ((s.seed >> 16) & 255) / 255f, cg = ((s.seed >> 8) & 255) / 255f, cb = (s.seed & 255) / 255f;
                mb.box(s.x, y + 0.16f, s.z, fx, fz, 0.30f, 0.20f, 0.16f, cr * 0.85f, cg * 0.85f, cb * 0.85f);
                mb.box(s.x, y + 0.34f, s.z, fx, fz, 0.22f, 0.13f, 0.03f, Math.min(1f, cr + 0.25f), Math.min(1f, cg + 0.25f), Math.min(1f, cb + 0.25f));
                break;
            }
            default: {
                float[] c = TENT[s.variant % TENT.length];
                mb.blob(s.x, y + 0.35f, s.z, s.size * 1.25f, 0.62f, 6, c[0], c[1], c[2], s.seed);
            }
        }
    }

    public static void rock(MeshBuilder mb, Rock r) {
        float snow = Math.max(0f, Math.min(1f, (r.y - 40f) / 160f)) * 0.55f;
        float base = 0.30f + 0.22f * r.tone;
        float cr = base + 0.04f + snow * (0.95f - base), cg = base + snow * (0.96f - base), cb = base - 0.02f + snow * (1f - base);
        mb.blob(r.x, r.y + r.radius * 0.18f, r.z, r.radius, 0.62f, 6, cr, cg, cb, r.seed);
        if (r.radius > 1.5f) {
            float a = (r.seed & 255) * 0.0245f;
            mb.blob(r.x + (float) Math.cos(a) * r.radius * 0.9f, r.y + r.radius * 0.05f, r.z + (float) Math.sin(a) * r.radius * 0.9f,
                    r.radius * 0.55f, 0.6f, 5, cr * 0.95f, cg * 0.95f, cb * 0.95f, r.seed + 7);
        }
    }
}
