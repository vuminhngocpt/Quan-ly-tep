package javax.microedition.lcdui;

import java.util.concurrent.atomic.AtomicBoolean;

public abstract class Canvas extends Displayable {
    public static final int UP = 1;
    public static final int DOWN = 6;
    public static final int LEFT = 2;
    public static final int RIGHT = 5;
    public static final int FIRE = 8;
    public static final int GAME_A = 9;
    public static final int GAME_B = 10;
    public static final int GAME_C = 11;
    public static final int GAME_D = 12;

    public static final int KEY_NUM0 = '0';
    public static final int KEY_NUM1 = '1';
    public static final int KEY_NUM2 = '2';
    public static final int KEY_NUM3 = '3';
    public static final int KEY_NUM4 = '4';
    public static final int KEY_NUM5 = '5';
    public static final int KEY_NUM6 = '6';
    public static final int KEY_NUM7 = '7';
    public static final int KEY_NUM8 = '8';
    public static final int KEY_NUM9 = '9';
    public static final int KEY_STAR = '*';
    public static final int KEY_POUND = '#';

    private static final ThreadLocal<Boolean> IN_PAINT = new ThreadLocal<Boolean>() {
        @Override
        protected Boolean initialValue() {
            return Boolean.FALSE;
        }
    };

    private static final ThreadLocal<Boolean> REPASS_IN_PROGRESS = new ThreadLocal<Boolean>() {
        @Override
        protected Boolean initialValue() {
            return Boolean.FALSE;
        }
    };

    private volatile int width = 240;
    private volatile int height = 320;
    private volatile boolean fullScreenMode = false;
    private final AtomicBoolean pendingRepaint = new AtomicBoolean(false);

    protected Canvas() {
        super();
        super.setSize(this.width, this.height);
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public void setScreenSize(int newWidth, int newHeight) {
        int nextW = newWidth > 0 ? newWidth : this.width;
        int nextH = newHeight > 0 ? newHeight : this.height;
        if (nextW == this.width && nextH == this.height) {
            return;
        }
        this.width = nextW;
        this.height = nextH;
        super.setSize(nextW, nextH);
        sizeChanged(nextW, nextH);
        requestRenderIfCurrent();
    }

    @Override
    protected void sizeChanged(int w, int h) {
    }

    public void setFullScreenMode(boolean mode) {
        if (this.fullScreenMode == mode) return;
        this.fullScreenMode = mode;
        requestRenderIfCurrent();
    }

    public boolean isFullScreenMode() {
        return fullScreenMode;
    }

    public boolean hasPointerEvents() {
        return true;
    }

    public boolean hasPointerMotionEvents() {
        return true;
    }

    public boolean hasRepeatEvents() {
        return true;
    }

    public boolean isDoubleBuffered() {
        return true;
    }

    public String getKeyName(int keyCode) {
        switch (keyCode) {
            case -1:
                return "Up";
            case -2:
                return "Down";
            case -3:
                return "Left";
            case -4:
                return "Right";
            case -5:
                return "Select";
            case -6:
                return "Soft1";
            case -7:
                return "Soft2";
            case -8:
                return "Clear";
            case KEY_NUM0:
                return "0";
            case KEY_NUM1:
                return "1";
            case KEY_NUM2:
                return "2";
            case KEY_NUM3:
                return "3";
            case KEY_NUM4:
                return "4";
            case KEY_NUM5:
                return "5";
            case KEY_NUM6:
                return "6";
            case KEY_NUM7:
                return "7";
            case KEY_NUM8:
                return "8";
            case KEY_NUM9:
                return "9";
            case KEY_STAR:
                return "*";
            case KEY_POUND:
                return "#";
            default:
                if (keyCode > 0 && keyCode < 127 && !Character.isISOControl(keyCode)) {
                    return String.valueOf((char) keyCode);
                }
                return "Key " + keyCode;
        }
    }

    public int getGameAction(int keyCode) {
        switch (keyCode) {
            case -1:
            case '2':
            case 'w':
            case 'W':
                return UP;
            case -2:
            case '8':
            case 'x':
            case 'X':
                return DOWN;
            case -3:
            case '4':
            case 'a':
            case 'A':
                return LEFT;
            case -4:
            case '6':
            case 'd':
            case 'D':
                return RIGHT;
            case -5:
            case '5':
            case '\n':
            case '\r':
                return FIRE;
            case '1':
            case 'q':
            case 'Q':
                return GAME_A;
            case '3':
            case 'e':
            case 'E':
                return GAME_B;
            case '7':
            case 'z':
            case 'Z':
                return GAME_C;
            case '9':
            case 'c':
            case 'C':
                return GAME_D;
            default:
                return 0;
        }
    }

    public int getKeyCode(int gameAction) {
        switch (gameAction) {
            case UP:
                return -1;
            case DOWN:
                return -2;
            case LEFT:
                return -3;
            case RIGHT:
                return -4;
            case FIRE:
                return -5;
            case GAME_A:
                return '1';
            case GAME_B:
                return '3';
            case GAME_C:
                return '7';
            case GAME_D:
                return '9';
            default:
                throw new IllegalArgumentException("Invalid gameAction: " + gameAction);
        }
    }

    public final void repaint() {
        repaint(0, 0, getWidth(), getHeight());
    }

    public void repaint(int x, int y, int clipWidth, int clipHeight) {
        if (Boolean.TRUE.equals(IN_PAINT.get())) {
            pendingRepaint.set(true);
            return;
        }
        requestRenderIfCurrent();
    }

    public void serviceRepaints() {
        if (Boolean.TRUE.equals(IN_PAINT.get())) {
            pendingRepaint.set(true);
            return;
        }
        pendingRepaint.set(false);
        requestRenderIfCurrent();
    }

    public void dispatchKeyPressed(int keyCode) {
        keyPressed(keyCode);
        requestRenderIfCurrent();
    }

    public void dispatchKeyReleased(int keyCode) {
        keyReleased(keyCode);
        requestRenderIfCurrent();
    }

    public void dispatchKeyRepeated(int keyCode) {
        keyRepeated(keyCode);
        requestRenderIfCurrent();
    }

    public void dispatchPointerPress(int x, int y) {
        pointerPressed(x, y);
        requestRenderIfCurrent();
    }

    public void dispatchPointerRelease(int x, int y) {
        pointerReleased(x, y);
        requestRenderIfCurrent();
    }

    public void dispatchPointerDrag(int x, int y) {
        pointerDragged(x, y);
        requestRenderIfCurrent();
    }

    void notifyShown() {
        showNotify();
    }

    void notifyHidden() {
        hideNotify();
    }

    private void requestRenderIfCurrent() {
        Display display = Display.getActiveDisplay();
        if (display == null) return;
        if (display.getCurrent() == this) {
            display.renderDisplayable(this);
        }
    }

    void invokePaint(Graphics g) {
        if (g == null) return;
        IN_PAINT.set(Boolean.TRUE);
        pendingRepaint.set(false);
        try {
            paint(g);
        } finally {
            IN_PAINT.remove();
        }
        if (pendingRepaint.getAndSet(false) && Boolean.FALSE.equals(REPASS_IN_PROGRESS.get())) {
            REPASS_IN_PROGRESS.set(Boolean.TRUE);
            try {
                requestRenderIfCurrent();
            } finally {
                REPASS_IN_PROGRESS.remove();
            }
        }
    }

    protected abstract void paint(Graphics g);

    protected void keyPressed(int keyCode) {
    }

    protected void keyReleased(int keyCode) {
    }

    protected void keyRepeated(int keyCode) {
    }

    protected void pointerPressed(int x, int y) {
    }

    protected void pointerReleased(int x, int y) {
    }

    protected void pointerDragged(int x, int y) {
    }

    protected void showNotify() {
    }

    protected void hideNotify() {
    }
}
