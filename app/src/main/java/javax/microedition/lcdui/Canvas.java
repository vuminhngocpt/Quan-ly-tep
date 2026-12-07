package javax.microedition.lcdui;

public abstract class Canvas extends Displayable {
    public static final int UP = 1;
    public static final int DOWN = 6;
    public static final int LEFT = 2;
    public static final int RIGHT = 5;
    public static final int FIRE = 8;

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

    protected Canvas() {
        super();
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
                return FIRE;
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
            default:
                return 0;
        }
    }

    public final void repaint() {
        repaint(0, 0, getWidth(), getHeight());
    }

    public void repaint(int x, int y, int width, int height) {
        Display display = Display.getActiveDisplay();
        if (display != null && display.getCurrent() == this) {
            display.renderDisplayable(this);
        }
    }

    public void serviceRepaints() {
        repaint();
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
