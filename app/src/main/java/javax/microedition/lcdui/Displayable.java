package javax.microedition.lcdui;

public abstract class Displayable {
    private String title;
    private int width = 240;
    private int height = 320;

    protected Displayable() {
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void setSize(int width, int height) {
        if (width > 0) this.width = width;
        if (height > 0) this.height = height;
    }

    public boolean isShown() {
        return true;
    }

    protected void sizeChanged(int w, int h) {
    }
}
