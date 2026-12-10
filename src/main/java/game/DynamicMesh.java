package game;

import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33.*;

/**
 * Siatka GPU wysylana co klatke (0.3.3, model gracza): jeden VAO/VBO z ukladem {@link MeshBuilder},
 * bufor GL_STREAM_DRAW z "osieroceniem" (glBufferData z null) przed zapisem, zeby nie czekac na GPU.
 * Bufor CPU i VBO rosna tylko, gdy siatka sie powiekszy - w ustalonym stanie brak alokacji.
 * Tworzyc, uzywac i zwalniac wylacznie w watku OpenGL.
 */
final class DynamicMesh {

    private final int vao, vbo;
    private FloatBuffer staging;
    private long capacityBytes;
    private int vertexCount;

    DynamicMesh(int initialFloats) {
        int floats = Math.max(MeshBuilder.FLOATS_PER_VERTEX * 3, initialFloats);
        staging = BufferUtils.createFloatBuffer(floats);
        capacityBytes = (long) floats * Float.BYTES;
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, capacityBytes, GL_STREAM_DRAW);
        Mesh.configureLayout();
        glBindVertexArray(0);
    }

    /** Wysyla {@code floatCount} pierwszych wartosci z {@code data} (uklad MeshBuilder). */
    void upload(float[] data, int floatCount) {
        vertexCount = floatCount / MeshBuilder.FLOATS_PER_VERTEX;
        if (vertexCount == 0) return;
        long bytes = (long) floatCount * Float.BYTES;
        if (floatCount > staging.capacity()) staging = BufferUtils.createFloatBuffer(floatCount + floatCount / 2);
        staging.clear();
        staging.put(data, 0, floatCount).flip();
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        if (bytes > capacityBytes) capacityBytes = (long) staging.capacity() * Float.BYTES;
        glBufferData(GL_ARRAY_BUFFER, capacityBytes, GL_STREAM_DRAW);   // osierocenie poprzedniej zawartosci
        glBufferSubData(GL_ARRAY_BUFFER, 0L, staging);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    int vertexCount() { return vertexCount; }

    void draw() {
        if (vertexCount == 0) return;
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, vertexCount);
        glBindVertexArray(0);
    }

    void dispose() {
        glDeleteBuffers(vbo);
        glDeleteVertexArrays(vao);
    }
}
