package wtf.moonlight.util.input;

import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** LWJGL2-style mouse helper on top of GLFW (1.8 org.lwjgl.input.Mouse). Coordinates are window pixels, origin bottom-left. */
public final class Mouse {
    private static final AtomicLong WHEEL = new AtomicLong();
    private static double lastX = Double.NaN;
    private static double lastY = Double.NaN;

    private Mouse() {
    }

    public static boolean isButtonDown(int button) {
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), button) == GLFW.GLFW_PRESS;
    }

    public static int getX() {
        return (int) Minecraft.getInstance().mouseHandler.xpos();
    }

    public static int getY() {
        return Minecraft.getInstance().getWindow().getScreenHeight() - (int) Minecraft.getInstance().mouseHandler.ypos();
    }

  /** Movement on X since the previous call. */
    public static int getDX() {
        double x = Minecraft.getInstance().mouseHandler.xpos();
        double d = Double.isNaN(lastX) ? 0 : x - lastX;
        lastX = x;
        return (int) Math.round(d);
    }

  /** Movement on Y (up positive, like LWJGL2) since the previous call. */
    public static int getDY() {
        double y = Minecraft.getInstance().mouseHandler.ypos();
        double d = Double.isNaN(lastY) ? 0 : lastY - y;
        lastY = y;
        return (int) Math.round(d);
    }

  /** Wheel movement since the previous call, in LWJGL2 units (120 per notch). */
    public static int getDWheel() {
        long value = WHEEL.getAndSet(0L);
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : value < Integer.MIN_VALUE ? Integer.MIN_VALUE : (int) value;
    }

    private static int eventDWheel;

    public static boolean hasWheel() {
        return true;
    }

  /** 1.8 event coordinates: GLFW has no event queue for the screens' polling code, so these are the current position. */
    public static int getEventX() {
        return getX();
    }

    public static int getEventY() {
        return getY();
    }

    public static int getButtonCount() {
        return GLFW.GLFW_MOUSE_BUTTON_LAST + 1;
    }
    private static int eventButton = -1;
    private static boolean eventButtonState;

  /** 1.8 Mouse.getEventButton(): button of the event being dispatched by LegacyScreen, -1 for move/wheel. */
    public static int getEventButton() {
        return eventButton;
    }

    public static boolean getEventButtonState() {
        return eventButtonState;
    }

    public static void setEventButton(int button, boolean pressed) {
        eventButton = button;
        eventButtonState = pressed;
    }

  /** 1.8 Mouse.getEventDWheel(): wheel of the event being dispatched (LegacyScreen.handleMouseInput), 120 per notch. */
    public static int getEventDWheel() {
        return eventDWheel;
    }

    public static void setEventDWheel(int wheel) {
        eventDWheel = wheel;
    }

  /** Called by the scroll hook with GLFW notches. */
    public static void addWheel(double notches) {
        WHEEL.getAndUpdate(current -> current + Math.round(notches * 120.0));
    }
}
