package game;

import static org.lwjgl.opengl.GL33.*;

/** Render sceny do tekstury (FBO) + pelnoekranowy przebieg z efektami ekranowymi. */
public class PostProcess {

    private Shader shader;
    private int fbo, colorTex, depthRb;
    private int width, height;
    private int emptyVao;

    public void init(int w, int h) {
        shader = new Shader("/shaders/post.vert", "/shaders/post.frag");
        emptyVao = glGenVertexArrays();
        resize(w, h);
    }

    public void resize(int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (fbo != 0) {
            glDeleteFramebuffers(fbo);
            glDeleteTextures(colorTex);
            glDeleteRenderbuffers(depthRb);
        }
        width = w;
        height = h;

        colorTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, colorTex);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

        depthRb = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, depthRb);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, w, h);

        fbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTex, 0);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depthRb);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            throw new RuntimeException("Framebuffer niekompletny!");
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    public void beginScene() {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, width, height);
    }

    /** Przenosi scene na ekran z efektami z CameraEffects (fx moze byc null = bez efektow). */
    public void endScene(CameraEffects fx, float time, float fade) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, width, height);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);

        shader.bind();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, colorTex);
        shader.setInt("uScene", 0);
        shader.setFloat("uAspect", (float) width / height);
        shader.setFloat("uTime", time);
        shader.setFloat("uVignette", fx != null ? fx.vignette : 0.15f);
        shader.setFloat("uAberration", fx != null ? fx.aberration : 0f);
        shader.setFloat("uDesat", fx != null ? fx.desat : 0f);
        shader.setFloat("uFrost", fx != null ? fx.frost : 0f);
        shader.setFloat("uBlur", fx != null ? fx.blur : 0f);
        shader.setFloat("uGrain", fx != null ? fx.grain : 0.02f);
        shader.setFloat("uWhite", fx != null ? fx.white : 0f);
        shader.setFloat("uCold", fx != null ? fx.cold : 0f);
        shader.setFloat("uPulse", fx != null ? fx.pulse : 0f);
        shader.setFloat("uFade", fade);

        glBindVertexArray(emptyVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindVertexArray(0);

        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
    }

    public void dispose() {
        if (shader != null) shader.dispose();
        glDeleteFramebuffers(fbo);
        glDeleteTextures(colorTex);
        glDeleteRenderbuffers(depthRb);
        glDeleteVertexArrays(emptyVao);
    }
}
