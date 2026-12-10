package javax.microedition.lcdui;

public class StringItem extends Item {
    public static final int PLAIN = 0;
    public static final int HYPERLINK = 1;
    public static final int BUTTON = 2;

    private String text;
    private int appearanceMode;
    private Font font;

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

    public void setPreferredSize(int width, int height) {
        // Stub preferred size for MIDP compatibility
    }
}
