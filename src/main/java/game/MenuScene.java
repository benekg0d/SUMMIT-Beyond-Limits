package game;

/**
 * Swiat w tle menu (0.3.4 - wydzielony z {@link Game}): powolny przelot kamery nad Obozem II w Dolinie Milczenia
 * (ziarno 8848). Tworzenie jest czysto CPU (watek tla ekranu ladowania).
 */
final class MenuScene {
    static final long MENU_SEED = 8848L;

    World world;
    Weather weather;
    float x, z, baseY, peakX, peakZ;

    /** Generuje teren i pogode menu; {@code t} (moze byc null) raportuje postep ekranowi ladowania. */
    void create(Settings settings, Loader.Task t) {
        world = new World(MENU_SEED);
        world.setLoadRadius(settings.viewDistance);
        if (t != null) t.progress(0.2f);
        weather = new Weather(MENU_SEED);
        WorldGenerator gen = world.getGenerator();
        EverestRegion.Waypoint c2 = gen.region().waypoint("camp2");
        if (t != null) t.progress(0.55f);
        float[] peak = gen.region().summit();
        x = c2.x;
        z = c2.z;
        peakX = peak[0];
        peakZ = peak[1];
        baseY = gen.groundHeight(x, z);
        world.preload(x, z, 4);
        if (t != null) t.progress(1f);
    }

    boolean ready() { return world != null; }

    /** Kamera przelotowa, pogoda, czastki i ambient tla menu. */
    void update(float dt, float time, Camera camera, ParticleSystem particles, SoundManager sound) {
        float ang = time * 0.035f;
        float cx = x + (float) Math.cos(ang) * 40f;
        float cz = z + (float) Math.sin(ang) * 40f;
        float cy = world.groundHeight(cx, cz) + 14f;
        float yaw = (float) Math.toDegrees(Math.atan2(peakX - cx, -(peakZ - cz))) + 18f * (float) Math.sin(time * 0.05f);
        camera.setAngles(yaw, 7f + 3f * (float) Math.sin(time * 0.08f));
        camera.setPosition(cx, cy, cz);
        camera.clearEffects();
        world.update(cx, cz);
        weather.update(dt, WorldGenerator.altitudeMeters(cy));
        particles.update(dt, cx, cy, cz, weather, world);
        if (sound != null) sound.updateAmbient(weather);
    }

    void render(Renderer renderer, Camera camera, Atmosphere atm, CameraEffects fx, float time, ParticleSystem particles) {
        atm.compute(weather, WorldGenerator.altitudeMeters(camera.getY()));
        renderer.render(world, camera, atm, weather, fx, time, 0f, particles);
    }
}
