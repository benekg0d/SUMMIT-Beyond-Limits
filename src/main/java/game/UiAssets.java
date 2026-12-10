package game;

import game.resources.ResourceManager;
import game.util.ResourceId;

/** Tekstury elementow interfejsu z makiet (summit:textures/ui/NAZWA.png) - przez ResourceManager (paczki zasobow moga je podmienic). */
public final class UiAssets {
    private UiAssets() {}

    /** Tekstura elementu UI albo null, gdy brak (wtedy HUD rysuje zastepnik). Tylko watek renderujacy. */
    public static Texture get(String name) {
        return ResourceManager.textureOrNull(ResourceId.parse("summit:textures/ui/" + name + ".png"));
    }

    public static void dispose() {
        ResourceManager.dispose();
    }
}
