package game;

import org.joml.Matrix4f;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL33.*;

/** Program shaderow ladowany z resources/shaders. */
public class Shader {

    private final int program;
    private final Map<String, Integer> uniforms = new HashMap<>();
    private final float[] matrixBuffer = new float[16];

    public Shader(String vertexResource, String fragmentResource) {
        int vs = compile(GL_VERTEX_SHADER, readResource(vertexResource));
        int fs = compile(GL_FRAGMENT_SHADER, readResource(fragmentResource));

        program = glCreateProgram();
        glAttachShader(program, vs);
        glAttachShader(program, fs);
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
            throw new RuntimeException("Blad linkowania shadera: " + glGetProgramInfoLog(program));
        }
        glDeleteShader(vs);
        glDeleteShader(fs);
    }

    private static String readResource(String path) {
        try (InputStream in = Shader.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new RuntimeException("Brak zasobu: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("Nie mozna wczytac " + path, e);
        }
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            throw new RuntimeException("Blad kompilacji shadera: " + glGetShaderInfoLog(shader));
        }
        return shader;
    }

    public void bind() { glUseProgram(program); }

    private int location(String name) {
        return uniforms.computeIfAbsent(name, n -> glGetUniformLocation(program, n));
    }

    public void setInt(String name, int v) { glUniform1i(location(name), v); }

    public void setFloat(String name, float v) { glUniform1f(location(name), v); }

    public void setVec2(String name, float x, float y) { glUniform2f(location(name), x, y); }

    public void setVec4(String name, float x, float y, float z, float w) { glUniform4f(location(name), x, y, z, w); }

    public void setVec3(String name, float x, float y, float z) { glUniform3f(location(name), x, y, z); }

    public void setMatrix4f(String name, Matrix4f m) {
        m.get(matrixBuffer);
        glUniformMatrix4fv(location(name), false, matrixBuffer);
    }

    public void dispose() { glDeleteProgram(program); }
}
