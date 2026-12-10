package game;

import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33.*;

/** Siatka na GPU: VAO + VBO. Layout: pos(3) color(3) anim(4) material(1). */
public class Mesh {

    private final int vao;
    private final int vbo;
    private final int vertexCount;

    public Mesh(float[] data, int floatCount) {
        vertexCount = floatCount / MeshBuilder.FLOATS_PER_VERTEX;

        FloatBuffer buffer = BufferUtils.createFloatBuffer(floatCount);
        buffer.put(data, 0, floatCount).flip();

        vao = glGenVertexArrays();
        vbo = glGenBuffers();

        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, buffer, GL_STATIC_DRAW);

        configureLayout();

        glBindVertexArray(0);
    }

    /** Uklad atrybutow wierzcholka MeshBuilder dla zwiazanego VAO/VBO (wspolny z {@link DynamicMesh}). */
    static void configureLayout() {
        int stride = MeshBuilder.FLOATS_PER_VERTEX * Float.BYTES;
        glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, stride, 3L * Float.BYTES);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(2, 4, GL_FLOAT, false, stride, 6L * Float.BYTES);   // animacja wiatrowa
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(3, 1, GL_FLOAT, false, stride, 10L * Float.BYTES);  // material (snieg / lod)
        glEnableVertexAttribArray(3);
    }

    public int getVertexCount() { return vertexCount; }

    public void draw() {
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, vertexCount);
        glBindVertexArray(0);
    }

    public void dispose() {
        glDeleteBuffers(vbo);
        glDeleteVertexArrays(vao);
    }
}
