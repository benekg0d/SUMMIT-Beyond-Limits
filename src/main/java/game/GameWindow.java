package game;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/**
 * Okno GLFW i kontekst OpenGL (0.3.4 - wydzielone z {@link Game}): tworzenie, rozmiar framebuffera i okna,
 * pelny ekran, VSync, przeliczanie pozycji kursora na jednostki wirtualne UI.
 */
final class GameWindow {

    /** Wywolywane po zmianie rozmiaru framebuffera (szerokosc, wysokosc &gt; 0). */
    interface ResizeListener { void resized(int fbWidth, int fbHeight); }

    long handle;
    int width = 1280, height = 720;          // piksele framebuffera
    int winW = 1280, winH = 720;             // rozmiar okna (do myszy)
    private int savedX = 100, savedY = 100, savedW = 1280, savedH = 720;
    private boolean fullscreen;
    private ResizeListener listener;

    /** Tworzy okno OpenGL 3.3 core i czysci je na czarno (bez bialego mignieca przed pierwsza klatka). */
    void create(String title, boolean vsync) {
        GLFWErrorCallback.createPrint(System.err).set();
        if (!glfwInit()) throw new IllegalStateException("Nie mozna uruchomic GLFW!");

        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE); // wymagane na macOS, nieszkodliwe gdzie indziej

        handle = glfwCreateWindow(width, height, title, 0, 0);
        if (handle == 0) throw new RuntimeException("Nie mozna utworzyc okna!");

        glfwMakeContextCurrent(handle);
        glfwSwapInterval(vsync ? 1 : 0);
        GL.createCapabilities();
        glClearColor(0f, 0f, 0f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        glfwSwapBuffers(handle);

        int[] fbw = new int[1], fbh = new int[1], ww = new int[1], wh = new int[1];
        glfwGetFramebufferSize(handle, fbw, fbh);
        glfwGetWindowSize(handle, ww, wh);
        width = fbw[0];
        height = fbh[0];
        winW = Math.max(1, ww[0]);
        winH = Math.max(1, wh[0]);
        savedW = winW;
        savedH = winH;

        glfwSetFramebufferSizeCallback(handle, (w, fbWidth, fbHeight) -> {
            width = fbWidth;
            height = fbHeight;
            if (fbHeight > 0 && fbWidth > 0) {
                glViewport(0, 0, fbWidth, fbHeight);
                if (listener != null) listener.resized(fbWidth, fbHeight);
            }
        });
        glfwSetWindowSizeCallback(handle, (w, nw, nh) -> {
            if (nw > 0 && nh > 0) {
                winW = nw;
                winH = nh;
            }
        });
    }

    void onResize(ResizeListener l) { listener = l; }

    /** Opis GPU do logu i debug (F3). */
    static String gpuName() { return String.valueOf(glGetString(GL_RENDERER)); }

    static String gpuInfo() {
        return glGetString(GL_VENDOR) + " | " + glGetString(GL_RENDERER) + " | OpenGL " + glGetString(GL_VERSION)
                + " | GLSL " + glGetString(GL_SHADING_LANGUAGE_VERSION);
    }

    boolean minimized() { return width <= 0 || height <= 0; }
    boolean shouldClose() { return glfwWindowShouldClose(handle); }
    void requestClose() { glfwSetWindowShouldClose(handle, true); }
    void swap() { glfwSwapBuffers(handle); }
    void setVsync(boolean on) { glfwSwapInterval(on ? 1 : 0); }
    boolean isFullscreen() { return fullscreen; }
    void setClipboard(String s) { glfwSetClipboardString(handle, s); }

    /** Skala UI: piksele framebuffera na jednostke wirtualna (720 jednostek wysokosci * skala uzytkownika). */
    float uiScale(Settings settings) { return height / 720f * settings.uiScale; }

    /** Pozycja kursora w jednostkach wirtualnych UI. */
    float[] uiCursor(Input input, Settings settings) {
        float scale = uiScale(settings);
        float mx = input.getCursorX() * ((float) width / winW) / scale;
        float my = input.getCursorY() * ((float) height / winH) / scale;
        return new float[]{mx, my};
    }

    void applyFullscreen(boolean full, boolean vsync) {
        if (full) {
            int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
            glfwGetWindowPos(handle, x, y);
            glfwGetWindowSize(handle, w, h);
            savedX = x[0];
            savedY = y[0];
            savedW = w[0];
            savedH = h[0];
            long monitor = glfwGetPrimaryMonitor();
            GLFWVidMode mode = glfwGetVideoMode(monitor);
            if (mode == null) return;
            glfwSetWindowMonitor(handle, monitor, 0, 0, mode.width(), mode.height(), mode.refreshRate());
        } else {
            glfwSetWindowMonitor(handle, 0L, savedX, savedY, savedW, savedH, GLFW_DONT_CARE);
        }
        fullscreen = full;
        glfwSwapInterval(vsync ? 1 : 0);
    }

    void destroy() {
        glfwDestroyWindow(handle);
        glfwTerminate();
    }
}
