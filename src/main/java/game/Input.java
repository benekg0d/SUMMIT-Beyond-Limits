package game;

import static org.lwjgl.glfw.GLFW.*;

/** Klawiatura (stan + zdarzenia "nacisniete w tej klatce"), mysz (look + wskaznik menu), kolko. */
public class Input {

    private final long window;
    private final boolean[] pressedEdge = new boolean[GLFW_KEY_LAST + 1];
    private final boolean[] mouseEdge = new boolean[8];
    private double deltaX, deltaY;
    private double lastX, lastY;
    private double cursorX, cursorY;
    private double scroll;
    private boolean first = true;
    private boolean captured = false;
    private final StringBuilder typed = new StringBuilder();

    public Input(long window) {
        this.window = window;

        glfwSetCursorPosCallback(window, (w, x, y) -> {
            if (first) {
                lastX = x;
                lastY = y;
                first = false;
            }
            deltaX += x - lastX;
            deltaY += y - lastY;
            lastX = x;
            lastY = y;
            cursorX = x;
            cursorY = y;
        });

        glfwSetKeyCallback(window, (w, key, scancode, action, mods) -> {
            if (action == GLFW_PRESS && key >= 0 && key <= GLFW_KEY_LAST) pressedEdge[key] = true;
        });

        glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
            if (action == GLFW_PRESS && button >= 0 && button < mouseEdge.length) mouseEdge[button] = true;
        });

        glfwSetScrollCallback(window, (w, xo, yo) -> scroll += yo);

        glfwSetCharCallback(window, (w, cp) -> {
            if (cp >= 32 && cp != 127 && typed.length() < 64) typed.appendCodePoint(cp);
        });
    }

    /** true = kursor ukryty i uwiezziony (gra), false = widoczny (menu). */
    public void setCaptured(boolean capture) {
        if (capture == captured) return;
        captured = capture;
        glfwSetInputMode(window, GLFW_CURSOR, capture ? GLFW_CURSOR_DISABLED : GLFW_CURSOR_NORMAL);
        first = true;       // unikamy skoku kamery po zmianie trybu
        deltaX = deltaY = 0;
    }

    public boolean isCaptured() { return captured; }

    private final java.util.Set<Integer> simulated = new java.util.HashSet<>();

    /** Symuluje wcisniecie/puszczenie klawisza (testy automatyczne, benchmark) - niezaleznie od GLFW. */
    public void setSimulated(int key, boolean down) {
        if (down) simulated.add(key); else simulated.remove(key);
    }

    public boolean isDown(int key) {
        return (!simulated.isEmpty() && simulated.contains(key)) || glfwGetKey(window, key) == GLFW_PRESS;
    }

    /** Czy klawisz zostal nacisniety od ostatniego endFrame(). */
    public boolean wasPressed(int key) {
        return key >= 0 && key <= GLFW_KEY_LAST && pressedEdge[key];
    }

    public boolean mouseDown(int button) {
        return glfwGetMouseButton(window, button) == GLFW_PRESS;
    }

    public boolean mouseClicked(int button) {
        return button >= 0 && button < mouseEdge.length && mouseEdge[button];
    }

    /** Pozycja kursora w pikselach okna (tak jak zglasza GLFW). */
    public float getCursorX() { return (float) cursorX; }
    public float getCursorY() { return (float) cursorY; }

    /** Znaki wpisane od ostatniego wywolania (pole tekstowe w menu, np. zmiana nazwy zapisu). */
    public String consumeTyped() {
        if (typed.length() == 0) return "";
        String t = typed.toString();
        typed.setLength(0);
        return t;
    }

    public float consumeScroll() {
        float s = (float) scroll;
        scroll = 0;
        return s;
    }

    public float consumeMouseX() {
        float d = (float) deltaX;
        deltaX = 0;
        return d;
    }

    public float consumeMouseY() {
        float d = (float) deltaY;
        deltaY = 0;
        return d;
    }

    /** Wywolywac raz na klatke po update - czysci zdarzenia "nacisniete". */
    public void endFrame() {
        java.util.Arrays.fill(pressedEdge, false);
        java.util.Arrays.fill(mouseEdge, false);
    }
}
