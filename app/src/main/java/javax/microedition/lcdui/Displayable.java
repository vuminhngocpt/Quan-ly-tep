package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.List;

public abstract class Displayable {
    private String title;
    private int width = 240;
    private int height = 320;
    private final List<Object> commands = new ArrayList<Object>();
    private Object commandListener;
    private Object ticker;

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
        int newW = width > 0 ? width : this.width;
        int newH = height > 0 ? height : this.height;
        if (newW != this.width || newH != this.height) {
            this.width = newW;
            this.height = newH;
            sizeChanged(this.width, this.height);
        }
    }

    public boolean isShown() {
        Display display = Display.getActiveDisplay();
        if (display == null) {
            return true;
        }
        return display.getCurrent() == this;
    }

    public void addCommand(Object cmd) {
        if (cmd != null && !commands.contains(cmd)) {
            commands.add(cmd);
        }
    }

    public void removeCommand(Object cmd) {
        if (cmd != null) {
            commands.remove(cmd);
        }
    }

    public void setCommandListener(Object listener) {
        this.commandListener = listener;
    }

    public Object getCommandListener() {
        return commandListener;
    }

    public void setTicker(Object ticker) {
        this.ticker = ticker;
    }

    public Object getTicker() {
        return ticker;
    }

    protected void sizeChanged(int w, int h) {
    }
}
