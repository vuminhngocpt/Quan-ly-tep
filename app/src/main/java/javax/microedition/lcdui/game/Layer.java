package javax.microedition.lcdui.game;

import javax.microedition.lcdui.Graphics;

public abstract class Layer {
    private volatile int x;
    private volatile int y;
    private volatile int width;
    private volatile int height;
    private volatile boolean visible = true;

    protected Layer(int width, int height) {
        validateAndSetSize(width, height);
    }

    private void validateAndSetSize(int width, int height) {
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Layer size cannot be negative: " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
    }

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public void move(int dx, int dy) {
        this.x += dx;
        this.y += dy;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    protected void setSize(int width, int height) {
        validateAndSetSize(width, height);
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public boolean isVisible() {
        return visible;
    }

    public abstract void paint(Graphics g);
}
