package javax.microedition.lcdui.game;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

public abstract class GameCanvas extends Canvas {
    public static final int UP_PRESSED = 1 << UP;
    public static final int DOWN_PRESSED = 1 << DOWN;
    public static final int LEFT_PRESSED = 1 << LEFT;
    public static final int RIGHT_PRESSED = 1 << RIGHT;
    public static final int FIRE_PRESSED = 1 << FIRE;
    public static final int GAME_A_PRESSED = 1 << GAME_A;
    public static final int GAME_B_PRESSED = 1 << GAME_B;
    public static final int GAME_C_PRESSED = 1 << GAME_C;
    public static final int GAME_D_PRESSED = 1 << GAME_D;

    private final boolean suppressKeyEvents;
    private int keyStates;
    private Graphics offscreenGraphics;

    protected GameCanvas(boolean suppressKeyEvents) {
        super();
        this.suppressKeyEvents = suppressKeyEvents;
    }

    protected Graphics getGraphics() {
        if (offscreenGraphics == null) {
            offscreenGraphics = new Graphics(new android.graphics.Canvas());
        }
        return offscreenGraphics;
    }

    public int getKeyStates() {
        int states = keyStates;
        keyStates = 0;
        return states;
    }

    public void flushGraphics(int x, int y, int width, int height) {
        repaint(x, y, width, height);
        serviceRepaints();
    }

    public void flushGraphics() {
        repaint();
        serviceRepaints();
    }

    @Override
    protected void keyPressed(int keyCode) {
        int action = getGameAction(keyCode);
        if (action > 0 && action < 31) {
            keyStates |= (1 << action);
        }
        if (!suppressKeyEvents) {
            super.keyPressed(keyCode);
        }
    }

    @Override
    protected void keyReleased(int keyCode) {
        if (!suppressKeyEvents) {
            super.keyReleased(keyCode);
        }
    }
}
