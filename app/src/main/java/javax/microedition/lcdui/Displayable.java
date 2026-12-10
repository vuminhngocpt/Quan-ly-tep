package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class Displayable {
    private final Object lock = new Object();
    private final List<Command> commands = new ArrayList<>();

    private volatile String title;
    private volatile int width = 240;
    private volatile int height = 320;
    private volatile CommandListener commandListener;
    private volatile Ticker ticker;

    protected Displayable() {
    }

    public void setTitle(String title) {
        this.title = title;
        requestRepaintIfShown();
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
        boolean changed = false;
        synchronized (lock) {
            if (newW != this.width || newH != this.height) {
                this.width = newW;
                this.height = newH;
                changed = true;
            }
        }
        if (changed) {
            sizeChanged(newW, newH);
        }
    }

    public boolean isShown() {
        Display display = Display.getActiveDisplay();
        if (display == null) {
            return false;
        }
        return display.getCurrent() == this;
    }

    public void addCommand(Command cmd) {
        if (cmd == null) {
            return;
        }
        synchronized (lock) {
            if (!commands.contains(cmd)) {
                commands.add(cmd);
            }
        }
    }

    public void removeCommand(Command cmd) {
        if (cmd == null) {
            return;
        }
        synchronized (lock) {
            commands.remove(cmd);
        }
    }

    public List<Command> getCommands() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(commands));
        }
    }

    public void setCommandListener(CommandListener listener) {
        this.commandListener = listener;
    }

    public CommandListener getCommandListener() {
        return commandListener;
    }

    public void invokeCommand(Command cmd) {
        if (cmd == null) {
            return;
        }
        CommandListener listener = this.commandListener;
        if (listener != null) {
            listener.commandAction(cmd, this);
        }
    }

    public void setTicker(Ticker ticker) {
        this.ticker = ticker;
        requestRepaintIfShown();
    }

    public Ticker getTicker() {
        return ticker;
    }

    protected void sizeChanged(int w, int h) {
    }

    private void requestRepaintIfShown() {
        Display display = Display.getActiveDisplay();
        if (display == null || display.getCurrent() != this) {
            return;
        }
        if (this instanceof Canvas) {
            ((Canvas) this).repaint();
        } else {
            display.renderDisplayable(this);
        }
    }
}
