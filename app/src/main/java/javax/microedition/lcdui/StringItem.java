package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class StringItem extends Item {
    public static final int PLAIN = 0;
    public static final int HYPERLINK = 1;
    public static final int BUTTON = 2;

    private String text;
    private int appearanceMode;
    private Font font;
    private ItemCommandListener itemCommandListener;
    private final List<Command> commands = new ArrayList<>();
    private Command defaultCommand;

    public StringItem(String label, String text) {
        this(label, text, PLAIN);
    }

    public StringItem(String label, String text, int appearanceMode) {
        super(label);
        this.text = text;
        this.appearanceMode = normalizeAppearanceMode(appearanceMode);
    }

    private static int normalizeAppearanceMode(int mode) {
        if (mode == PLAIN || mode == HYPERLINK || mode == BUTTON) {
            return mode;
        }
        return PLAIN;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public int getAppearanceMode() {
        return appearanceMode;
    }

    public void setFont(Font font) {
        this.font = font;
    }

    public Font getFont() {
        if (font != null) {
            return font;
        }
        try {
            return Font.getDefaultFont();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void addCommand(Command cmd) {
        if (cmd == null) return;
        synchronized (commands) {
            if (!commands.contains(cmd)) {
                commands.add(cmd);
            }
        }
    }

    public void removeCommand(Command cmd) {
        if (cmd == null) return;
        synchronized (commands) {
            commands.remove(cmd);
            if (defaultCommand == cmd) {
                defaultCommand = null;
            }
        }
    }

    public void setDefaultCommand(Command cmd) {
        synchronized (commands) {
            this.defaultCommand = cmd;
            if (cmd != null && !commands.contains(cmd)) {
                commands.add(cmd);
            }
        }
    }

    public Command getDefaultCommand() {
        synchronized (commands) {
            return defaultCommand;
        }
    }

    public List<Command> getCommands() {
        synchronized (commands) {
            return Collections.unmodifiableList(new ArrayList<>(commands));
        }
    }

    public void setItemCommandListener(ItemCommandListener listener) {
        this.itemCommandListener = listener;
    }

    public ItemCommandListener getItemCommandListener() {
        return itemCommandListener;
    }

    public void notifyStateChanged() {
        // Hook for MIDP state change notification
    }
}
