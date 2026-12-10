package javax.microedition.lcdui.game;

import android.graphics.Bitmap;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

public abstract class GameCanvas extends Canvas {
    public static final int UP_PRESSED = 1 << 1;
    public static final int DOWN_PRESSED = 1 << 2;
    public static final int LEFT_PRESSED = 1 << 3;
    public static final int RIGHT_PRESSED = 1 << 4;
    public static final int FIRE_PRESSED = 1 << 5;
    public static final int GAME_A_PRESSED = 1 << 6;
    public static final int GAME_B_PRESSED = 1 << 7;
    public static final int GAME_C_PRESSED = 1 << 8;
    public static final int GAME_D_PRESSED = 1 << 9;

    private final boolean suppressKeyEvents;
    private int keyStates;
    private Bitmap backBuffer;
    private Graphics offscreenGraphics;

    protected GameCanvas(boolean suppressKeyEvents) {
        super();
        this.suppressKeyEvents = suppressKeyEvents;
    }

    private Bitmap ensureBackBuffer() {
        int w = Math.max(240, Math.min(1280, getWidth() > 0 ? getWidth() : 240));
        int h = Math.max(320, Math.min(1280, getHeight() > 0 ? getHeight() : 320));
        if (backBuffer == null || backBuffer.isRecycled() || backBuffer.getWidth() != w || backBuffer.getHeight() != h) {
            if (backBuffer != null && !backBuffer.isRecycled()) {
                try {
                    backBuffer.recycle();
                } catch (Throwable ignored) {
                }
            }
            backBuffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            offscreenGraphics = new Graphics(new android.graphics.Canvas(backBuffer));
        } else if (offscreenGraphics == null) {
            offscreenGraphics = new Graphics(new android.graphics.Canvas(backBuffer));
        }
        return backBuffer;
    }

    @Override
    public void setScreenSize(int width, int height) {
        super.setScreenSize(width, height);
        ensureBackBuffer();
    }

    protected Graphics getGraphics() {
        ensureBackBuffer();
        return offscreenGraphics;
    }

    public int getKeyStates() {
        int states = keyStates;
        keyStates = 0;
        return states;
    }

    private int mapActionToPressedMask(int action) {
        if (action == UP) return UP_PRESSED;
        if (action == DOWN) return DOWN_PRESSED;
        if (action == LEFT) return LEFT_PRESSED;
        if (action == RIGHT) return RIGHT_PRESSED;
        if (action == FIRE) return FIRE_PRESSED;
        if (action == GAME_A) return GAME_A_PRESSED;
        if (action == GAME_B) return GAME_B_PRESSED;
        if (action == GAME_C) return GAME_C_PRESSED;
        if (action == GAME_D) return GAME_D_PRESSED;
        if (action > 0 && action < 31) return 1 << action;
        return 0;
    }

    @Override
    public void paint(Graphics g) {
        if (backBuffer != null && !backBuffer.isRecycled() && g != null) {
            android.graphics.Canvas target = g.getAndroidCanvas();
            if (target != null) {
                target.drawBitmap(backBuffer, 0f, 0f, null);
            }
        }
    }

    public void flushGraphics(int x, int y, int width, int height) {
        ensureBackBuffer();
        repaint(x, y, width, height);
        serviceRepaints();
    }

    public void flushGraphics() {
        ensureBackBuffer();
        repaint();
        serviceRepaints();
    }

    @Override
    protected void keyPressed(int keyCode) {
        int action = getGameAction(keyCode);
        int mask = mapActionToPressedMask(action);
        if (mask != 0) {
            keyStates |= mask;
        }
        if (!suppressKeyEvents) {
            super.keyPressed(keyCode);
        }
    }

    @Override
    protected void keyReleased(int keyCode) {
        int action = getGameAction(keyCode);
        int mask = mapActionToPressedMask(action);
        if (mask != 0) {
            keyStates &= ~mask;
        }
        if (!suppressKeyEvents) {
            super.keyReleased(keyCode);
        }
    }
}
