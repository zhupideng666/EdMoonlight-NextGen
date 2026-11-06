package wtf.moonlight.util.render.legacy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * The 1.8 {@code GuiScreen} API on top of a 1.21 {@link Screen}, so the client's own screens keep their 1.8 structure.
 * Key codes are GLFW codes ({@link Keyboard}). 1.8 delivered a character and its key in one {@code keyTyped} call;
 * 1.21 sends them separately, so key presses arrive as {@code keyTyped('\0', key)} and typed characters as
 * {@code keyTyped(c, 0)}.
 */
public abstract class LegacyScreen extends Screen {
    protected final Minecraft mc = Minecraft.getInstance();
    protected final List<LegacyButton> buttonList = new ArrayList<>();
    protected Font fontRendererObj;
    private LegacyButton selectedButton;
    private MouseButtonEvent lastClick;
    private boolean lastDoubleClick;
    private int eventButton = -1;
    private long lastMouseEvent;

    protected LegacyScreen() {
        this(Component.empty());
    }

    protected LegacyScreen(Component title) {
        super(title);
        this.fontRendererObj = Minecraft.getInstance().font;
    }

    // ------------------------------------------------------------------ 1.8 API

    public void initGui() {
    }

    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        for (LegacyButton button : this.buttonList) {
            button.drawButton(this.mc, mouseX, mouseY);
        }
        super.extractRenderState(RenderContext.graphics(), mouseX, mouseY, partialTicks);
    }

    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.gui.setScreen(null);
        }
    }

    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (mouseButton == 0) {
            for (LegacyButton button : new ArrayList<>(this.buttonList)) {
                if (button.mousePressed(this.mc, mouseX, mouseY)) {
                    this.selectedButton = button;
                    button.playPressSound(this.mc.getSoundManager());
                    this.actionPerformed(button);
                    break;
                }
            }
        }
        if (this.lastClick != null) {
            super.mouseClicked(this.lastClick, this.lastDoubleClick);
        }
    }

    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (this.selectedButton != null && state == 0) {
            this.selectedButton.mouseReleased(mouseX, mouseY);
            this.selectedButton = null;
        }
    }

    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
    }

    protected void actionPerformed(LegacyButton button) throws IOException {
    }

    /** 1.8 called this per mouse event; here it runs for press, release and wheel events (state in {@link Mouse#getEventButton()} etc.). */
    public void handleMouseInput() throws IOException {
    }

    public void updateScreen() {
    }

    public void onGuiClosed() {
    }

    /** EdMoonlight 1.8 GuiScreen addition: true = InvMove must not move the player while this screen is open. */
    public boolean GuiInvMove() {
        return true;
    }

    public boolean doesGuiPauseGame() {
        return true;
    }

    /** Out of world: the main menu sky (as EdMoonlight's GuiScreen did); in world: the vanilla dim/blur. */
    public void drawDefaultBackground() {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null) {
            return;
        }
        if (MenuSky.active()) {
            MenuSky.drawScene(this.width, this.height);
        } else {
            super.extractBackground(g, 0, 0, 0.0F);
        }
    }

    public void drawCenteredString(Font font, String text, int x, int y, int color) {
        wtf.moonlight.util.render.RenderUtil.drawVanillaShadow(font, text, x - font.width(text) / 2.0F, y, color);
    }

    public void drawCenteredString(Font font, String text, float x, float y, int color) {
        wtf.moonlight.util.render.RenderUtil.drawVanillaShadow(font, text, x - font.width(text) / 2.0F, y, color);
    }

    public void drawString(Font font, String text, int x, int y, int color) {
        wtf.moonlight.util.render.RenderUtil.drawVanillaShadow(font, text, x, y, color);
    }

    // ------------------------------------------------------------------ 1.8 static helpers

    public static boolean isCtrlKeyDown() {
        return Keyboard.isKeyDown(GLFW.GLFW_KEY_LEFT_CONTROL) || Keyboard.isKeyDown(GLFW.GLFW_KEY_RIGHT_CONTROL);
    }

    public static boolean isShiftKeyDown() {
        return Keyboard.isKeyDown(GLFW.GLFW_KEY_LEFT_SHIFT) || Keyboard.isKeyDown(GLFW.GLFW_KEY_RIGHT_SHIFT);
    }

    public static boolean isAltKeyDown() {
        return Keyboard.isKeyDown(GLFW.GLFW_KEY_LEFT_ALT) || Keyboard.isKeyDown(GLFW.GLFW_KEY_RIGHT_ALT);
    }

    public static boolean isKeyComboCtrlA(int key) {
        return key == GLFW.GLFW_KEY_A && isCtrlKeyDown() && !isShiftKeyDown() && !isAltKeyDown();
    }

    public static boolean isKeyComboCtrlC(int key) {
        return key == GLFW.GLFW_KEY_C && isCtrlKeyDown() && !isShiftKeyDown() && !isAltKeyDown();
    }

    public static boolean isKeyComboCtrlV(int key) {
        return key == GLFW.GLFW_KEY_V && isCtrlKeyDown() && !isShiftKeyDown() && !isAltKeyDown();
    }

    public static boolean isKeyComboCtrlX(int key) {
        return key == GLFW.GLFW_KEY_X && isCtrlKeyDown() && !isShiftKeyDown() && !isAltKeyDown();
    }

    public static String getClipboardString() {
        return Minecraft.getInstance().keyboardHandler.getClipboard();
    }

    public static void setClipboardString(String text) {
        if (text != null && !text.isEmpty()) {
            Minecraft.getInstance().keyboardHandler.setClipboard(text);
        }
    }

    // ------------------------------------------------------------------ 1.21 → 1.8 bridge

    @Override
    protected void init() {
        this.fontRendererObj = this.font;
        this.buttonList.clear();
        this.initGui();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        GuiGraphicsExtractor previous = RenderContext.push(graphics);
        try {
            Draw2D.resetFrame();
            this.drawScreen(mouseX, mouseY, partialTicks);
        } finally {
            RenderContext.pop(previous);
        }
    }

    /** 1.8 screens draw their own background in drawScreen (drawDefaultBackground). */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        this.dispatchKey('\0', event.key());
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        String text = event.codepointAsString();
        for (int i = 0; i < text.length(); i++) {
            this.dispatchKey(text.charAt(i), 0);
        }
        return true;
    }

    private void dispatchKey(char c, int key) {
        try {
            this.keyTyped(c, key);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        this.lastClick = event;
        this.lastDoubleClick = doubleClick;
        this.eventButton = event.button();
        this.lastMouseEvent = System.currentTimeMillis();
        try {
            this.mouseClicked((int) event.x(), (int) event.y(), event.button());
            Mouse.setEventButton(event.button(), true);
            this.handleMouseInput();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            this.lastClick = null;
            Mouse.setEventButton(-1, false);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.eventButton = -1;
        this.mouseReleased((int) event.x(), (int) event.y(), event.button());
        Mouse.setEventButton(event.button(), false);
        try {
            this.handleMouseInput();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            Mouse.setEventButton(-1, false);
        }
        super.mouseReleased(event);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.eventButton != -1) {
            this.mouseClickMove((int) event.x(), (int) event.y(), this.eventButton, System.currentTimeMillis() - this.lastMouseEvent);
        }
        super.mouseDragged(event, dragX, dragY);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        Mouse.setEventDWheel((int) Math.round(scrollY * 120.0));
        try {
            this.handleMouseInput();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            Mouse.setEventDWheel(0);
        }
        super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        return true;
    }

    @Override
    public void tick() {
        this.updateScreen();
    }

    @Override
    public void removed() {
        this.onGuiClosed();
    }

    @Override
    public boolean isPauseScreen() {
        return this.doesGuiPauseGame();
    }

    /** ESC goes through keyTyped like in 1.8. */
    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
