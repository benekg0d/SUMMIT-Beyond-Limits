package game;

import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33.*;

/** Rysuje niebo i swiat (siatki chunkow) do FBO. Siatki GPU zyja tutaj, nie w Chunk. */
public class Renderer {

    private static final int MESH_BUILDS_PER_FRAME = 8;

    private Shader shader;
    private Shader skyShader;
    private int emptyVao;
    private PostProcess post;
    private int viewportH = 720;

    private final Map<Chunk, Mesh> meshes = new HashMap<>();
    private final List<Chunk> dirtyList = new ArrayList<>();

    public void init(int width, int height) {
        shader = new Shader("/shaders/block.vert", "/shaders/block.frag");
        skyShader = new Shader("/shaders/sky.vert", "/shaders/sky.frag");
        emptyVao = glGenVertexArrays();
        post = new PostProcess();
        post.init(width, height);
        viewportH = height;

        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        glFrontFace(GL_CCW);
    }

    public void resize(int w, int h) {
        viewportH = h;
        post.resize(w, h);
    }

    /** Zwalnia wszystkie siatki (zmiana swiata). */
    public void clearMeshes() {
        for (Mesh m : meshes.values()) m.dispose();
        meshes.clear();
    }

    /** Rysuje klatke 3D + przebieg post-processingu. UI rysuje sie dopiero po tej metodzie. */
    public void render(World world, Camera camera, Atmosphere atm, Weather weather,
                       CameraEffects fx, float time, float fade, ParticleSystem particles) {
        for (Chunk removed : world.drainRemoved()) {
            Mesh m = meshes.remove(removed);
            if (m != null) m.dispose();
        }
        rebuildDirtyChunks(world, camera);

        post.beginScene();
        glClearColor(atm.horizon[0], atm.horizon[1], atm.horizon[2], 1f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

        drawSky(camera, atm, time, weather);

        float fogEnd = world.getLoadRadius() * Chunk.SIZE * 0.92f * atm.fogEndScale;
        shader.bind();
        shader.setMatrix4f("uProjection", camera.getProjection());
        shader.setMatrix4f("uView", camera.getView());
        shader.setVec3("uEye", camera.getX(), camera.getY(), camera.getZ());
        shader.setVec3("uFogColor", atm.fog[0], atm.fog[1], atm.fog[2]);
        shader.setFloat("uFogStart", fogEnd * (0.25f + 0.25f * atm.fogEndScale));
        shader.setFloat("uFogEnd", fogEnd);
        shader.setVec3("uTint", atm.tint[0], atm.tint[1], atm.tint[2]);
        // wiatr dla animacji lin, flag i drzew (kierunek DOKAD, sila 0..1.3, czas)
        shader.setVec4("uWind", weather.windToX(), weather.windToZ(),
                Math.min(1.3f, weather.getWindSpeedMs() / 20f), weather.getTime());

        float forwardX = camera.getForwardX(), forwardZ = camera.getForwardZ();
        for (Map.Entry<Chunk, Mesh> e : meshes.entrySet()) {
            Chunk c = e.getKey();
            float dx = c.getWorldX() + Chunk.SIZE / 2f - camera.getX();
            float dz = c.getWorldZ() + Chunk.SIZE / 2f - camera.getZ();
            // odrzucamy chunki wyraznie za plecami (zapas na wielkosc chunka i drzew)
            if (dx * forwardX + dz * forwardZ < -40f) continue;
            e.getValue().draw();
        }

        if (particles != null) particles.render(camera, atm, fogEnd, viewportH);

        post.endScene(fx, time, fade);
    }

    private void drawSky(Camera camera, Atmosphere atm, float time, Weather weather) {
        Matrix4f v = camera.getView();
        Matrix4f p = camera.getProjection();
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        skyShader.bind();
        skyShader.setVec3("uRight", v.m00(), v.m10(), v.m20());
        skyShader.setVec3("uUp", v.m01(), v.m11(), v.m21());
        skyShader.setVec3("uForward", -v.m02(), -v.m12(), -v.m22());
        skyShader.setFloat("uTanHalf", 1f / p.m11());
        skyShader.setFloat("uAspect", p.m11() / p.m00());
        skyShader.setVec3("uHorizon", atm.horizon[0], atm.horizon[1], atm.horizon[2]);
        skyShader.setVec3("uZenith", atm.zenith[0], atm.zenith[1], atm.zenith[2]);
        skyShader.setVec3("uSunDir", 0.45f, 0.80f, 0.40f);
        skyShader.setFloat("uSunStrength", atm.sunStrength);
        skyShader.setFloat("uCloud", atm.cloud);
        skyShader.setFloat("uTime", time);
        skyShader.setVec2("uWind", weather.getTime() * 0.004f * weather.windToX(), weather.getTime() * 0.004f * weather.windToZ());
        glBindVertexArray(emptyVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindVertexArray(0);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
    }

    /** Przebudowuje siatki "brudnych" chunkow - najblizsze pierwsze, z limitem na klatke. */
    private void rebuildDirtyChunks(World world, Camera camera) {
        dirtyList.clear();
        for (Chunk c : world.getChunks()) {
            if (c.isDirty()) dirtyList.add(c);
        }
        if (dirtyList.isEmpty()) return;

        final float tx = camera.getX();
        final float tz = camera.getZ();
        dirtyList.sort((a, b) -> Float.compare(dist2(a, tx, tz), dist2(b, tx, tz)));

        int n = Math.min(MESH_BUILDS_PER_FRAME, dirtyList.size());
        for (int i = 0; i < n; i++) {
            Chunk chunk = dirtyList.get(i);
            MeshBuilder mb = chunk.buildMesh(world);

            Mesh old = meshes.remove(chunk);
            if (old != null) old.dispose();
            if (mb.vertexCount() > 0) {
                meshes.put(chunk, new Mesh(mb.data(), mb.size()));
            }
        }
    }

    private static float dist2(Chunk c, float tx, float tz) {
        float dx = c.getWorldX() + Chunk.SIZE / 2f - tx;
        float dz = c.getWorldZ() + Chunk.SIZE / 2f - tz;
        return dx * dx + dz * dz;
    }

    public void dispose() {
        for (Mesh m : meshes.values()) m.dispose();
        meshes.clear();
        if (shader != null) shader.dispose();
        if (skyShader != null) skyShader.dispose();
        if (post != null) post.dispose();
        glDeleteVertexArrays(emptyVao);
    }
}
