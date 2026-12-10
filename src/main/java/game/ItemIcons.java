package game;

import game.items.ItemType;

/** Proste ikony przedmiotow rysowane z prymitywow Ui (bez tekstur): kafelek, symbol, pasek ladunku, liczba. */
public final class ItemIcons {
    private ItemIcons() {}

    private static final int TILE = Ui.argb(255, 24, 30, 40);

    // ikony PNG (summit:textures/items/..., przez ResourceManager - paczki moga je podmienic); bez pliku - rysunek z prymitywow
    /** Tekstura ikony (ResourceManager: paczki zasobow > mod > zasoby bazowe) albo null, gdy przedmiot nie ma ikony. */
    private static Texture texture(ItemType t) {
        return t.icon == null ? null : game.resources.ResourceManager.textureOrNull(t.icon);
    }

    /** Zwalnia tekstury ikon (przy zamykaniu gry). */
    public static void dispose() {
        game.resources.ResourceManager.dispose();
    }

    /** Rysuje przedmiot w kwadracie (x, y, size). */
    public static void draw(Ui ui, ItemType t, float x, float y, float size, float charge01, int count, boolean broken) {
        int c = t.color;
        int dim = broken ? Ui.argb(255, 120, 60, 55) : c;
        float cx = x + size / 2f, cy = y + size / 2f - size * 0.04f, u = size / 100f;
        Texture icon = texture(t);
        if (icon != null) {
            float pad = size * 0.07f;
            ui.image(icon, x + pad, y + pad * 0.6f, size - 2f * pad, size - 2f * pad, broken ? Ui.argb(255, 255, 140, 130) : Ui.argb(255, 255, 255, 255));
        }
        if (icon == null) switch (t.id.toString()) {
            case "summit:water_bottle":{
                float w = 30f * u, h = 56f * u;
                ui.rect(cx - w / 2f, cy - h / 2f + 6f * u, w, h - 6f * u, Ui.argb(255, 40, 60, 80));
                ui.rect(cx - w * 0.2f, cy - h / 2f, w * 0.4f, 8f * u, dim);
                float fill = (h - 10f * u) * charge01;
                ui.rect(cx - w / 2f + 2f * u, cy + h / 2f - 2f * u - fill, w - 4f * u, fill, Ui.argb(255, 70, 185, 235));
                break;
            }
            case "summit:oxygen_bottle":{
                float w = 26f * u, h = 62f * u;
                ui.rect(cx - w / 2f, cy - h / 2f + 6f * u, w, h - 6f * u, dim);
                ui.rect(cx - w * 0.25f, cy - h / 2f, w * 0.5f, 8f * u, Ui.argb(255, 200, 205, 210));
                ui.textCentered("O2", cx, cy - 2f * u, 17f * u, Ui.argb(255, 12, 24, 40));
                break;
            }
            case "summit:fuel":{
                float w = 34f * u, h = 48f * u;
                ui.rect(cx - w / 2f, cy - h / 2f + 8f * u, w, h - 8f * u, dim);
                ui.rect(cx - w * 0.25f, cy - h / 2f, w * 0.5f, 10f * u, Ui.argb(255, 190, 195, 200));
                ui.triangle(cx - 7f * u, cy + 14f * u, cx + 7f * u, cy + 14f * u, cx, cy - 8f * u, Ui.argb(255, 255, 230, 120));
                break;
            }
            case "summit:rope":{
                ui.arc(cx, cy, 24f * u, 7f * u, 0f, 360f, dim);
                ui.arc(cx, cy, 13f * u, 6f * u, 0f, 360f, dim);
                break;
            }
            case "summit:ice_screw":{
                for (int i = 0; i < 3; i++) ui.rect(cx - 5f * u + i * 9f * u - 9f * u, cy - 20f * u, 3.5f * u, 40f * u, dim);
                break;
            }
            case "summit:energy_bar": case "summit:chocolate":{
                ui.rect(cx - 26f * u, cy - 12f * u, 52f * u, 24f * u, dim);
                ui.rect(cx - 26f * u, cy - 12f * u, 9f * u, 24f * u, Ui.argb(110, 255, 255, 255));
                ui.rect(cx + 6f * u, cy - 12f * u, 3f * u, 24f * u, Ui.argb(90, 0, 0, 0));
                break;
            }
            case "summit:dried_meal":{
                ui.rect(cx - 20f * u, cy - 14f * u, 40f * u, 30f * u, dim);
                ui.rect(cx - 20f * u, cy - 14f * u, 40f * u, 7f * u, Ui.argb(255, 235, 235, 225));
                break;
            }
            case "summit:tent":{
                ui.triangle(cx - 30f * u, cy + 20f * u, cx + 30f * u, cy + 20f * u, cx, cy - 22f * u, dim);
                ui.triangle(cx - 8f * u, cy + 20f * u, cx + 8f * u, cy + 20f * u, cx, cy - 2f * u, Ui.argb(255, 24, 30, 40));
                break;
            }
            case "summit:ice_axe":{
                ui.rect(cx - 2.5f * u, cy - 26f * u, 5f * u, 54f * u, Ui.argb(255, 190, 150, 100));
                ui.rect(cx - 16f * u, cy - 28f * u, 32f * u, 6f * u, dim);
                break;
            }
            case "summit:crampons":{
                ui.rect(cx - 22f * u, cy - 4f * u, 44f * u, 8f * u, dim);
                for (int i = 0; i < 5; i++) ui.triangle(cx - 20f * u + i * 10f * u, cy + 4f * u, cx - 14f * u + i * 10f * u, cy + 4f * u, cx - 17f * u + i * 10f * u, cy + 20f * u, dim);
                break;
            }
            case "summit:stove":{
                ui.rect(cx - 18f * u, cy - 4f * u, 36f * u, 22f * u, dim);
                ui.rect(cx - 24f * u, cy - 10f * u, 48f * u, 6f * u, Ui.argb(255, 150, 155, 160));
                break;
            }
            case "summit:first_aid":{
                ui.rect(cx - 24f * u, cy - 18f * u, 48f * u, 36f * u, Ui.argb(255, 235, 235, 235));
                ui.rect(cx - 4f * u, cy - 12f * u, 8f * u, 24f * u, dim);
                ui.rect(cx - 12f * u, cy - 4f * u, 24f * u, 8f * u, dim);
                break;
            }
            case "summit:dexamethasone": case "summit:diamox":{
                ui.disc(cx - 8f * u, cy, 12f * u, dim);
                ui.disc(cx + 12f * u, cy + 8f * u, 9f * u, Ui.argb(255, 220, 220, 220));
                break;
            }
            case "summit:helmet":{
                ui.arc(cx, cy + 8f * u, 26f * u, 12f * u, 180f, 360f, dim);
                ui.rect(cx - 30f * u, cy + 6f * u, 60f * u, 5f * u, dim);
                break;
            }
            case "summit:goggles":{
                ui.disc(cx - 14f * u, cy, 13f * u, dim);
                ui.disc(cx + 14f * u, cy, 13f * u, dim);
                ui.rect(cx - 22f * u, cy - 2f * u, 44f * u, 4f * u, Ui.argb(255, 40, 40, 44));
                break;
            }
            case "summit:light_jacket": case "summit:down_jacket":{
                ui.rect(cx - 18f * u, cy - 22f * u, 36f * u, 46f * u, dim);
                ui.rect(cx - 34f * u, cy - 20f * u, 16f * u, 30f * u, dim);
                ui.rect(cx + 18f * u, cy - 20f * u, 16f * u, 30f * u, dim);
                if (t == ItemType.DOWN_JACKET) for (int i = 0; i < 3; i++) ui.rect(cx - 18f * u, cy - 10f * u + i * 12f * u, 36f * u, 2.5f * u, Ui.argb(90, 0, 0, 0));
                break;
            }
            case "summit:gloves":{
                ui.rect(cx - 16f * u, cy - 4f * u, 32f * u, 26f * u, dim);
                for (int i = 0; i < 4; i++) ui.rect(cx - 16f * u + i * 8.5f * u, cy - 24f * u, 6.5f * u, 22f * u, dim);
                break;
            }
            case "summit:boots":{
                ui.rect(cx - 14f * u, cy - 24f * u, 22f * u, 38f * u, dim);
                ui.rect(cx - 14f * u, cy + 10f * u, 40f * u, 14f * u, Ui.argb(255, 50, 40, 32));
                break;
            }
            case "summit:pack_small": case "summit:pack_large":{
                float s = t == ItemType.PACK_LARGE ? 1f : 0.8f;
                ui.rect(cx - 22f * u * s, cy - 26f * u * s, 44f * u * s, 54f * u * s, dim);
                ui.rect(cx - 15f * u * s, cy + 2f * u * s, 30f * u * s, 18f * u * s, Ui.argb(80, 0, 0, 0));
                break;
            }
            case "summit:harness":{
                ui.arc(cx, cy - 6f * u, 20f * u, 6f * u, 0f, 360f, dim);
                ui.rect(cx - 22f * u, cy + 10f * u, 44f * u, 6f * u, dim);
                break;
            }
            case "summit:o2_mask":{
                ui.disc(cx, cy, 20f * u, dim);
                ui.disc(cx, cy + 6f * u, 8f * u, Ui.argb(255, 40, 40, 44));
                break;
            }
            default:
                ui.disc(cx, cy, 20f * u, dim);
        }
        // pasek ladunku / wytrzymalosci
        if (t.hasMeter() && (t.chargeType != game.items.ChargeType.WATER || icon != null)) {
            float bw = size - 12f * u, by = y + size - 10f * u;
            ui.rect(x + 6f * u, by, bw, 4f * u, Ui.argb(255, 12, 16, 22));
            int bc = charge01 > 0.5f ? Ui.argb(255, 110, 215, 130) : (charge01 > 0.2f ? Ui.argb(255, 245, 190, 70) : Ui.argb(255, 240, 85, 75));
            ui.rect(x + 6f * u, by, bw * Math.max(0f, Math.min(1f, charge01)), 4f * u, bc);
        }
        if (count > 1) ui.textRight("x" + count, x + size - 5f * u, y + size - 22f * u, Math.max(10f, 15f * u), Ui.argb(255, 236, 242, 248));
    }

    public static void draw(Ui ui, Stack s, float x, float y, float size) {
        draw(ui, s.type, x, y, size, s.charge01(), s.count, s.broken());
    }
}
