package javax.microedition.lcdui;

public class Spacer extends Item {
    private int minWidth;
    private int minHeight;

    public Spacer(int minWidth, int minHeight) {
        super(null);
        setMinimumSize(minWidth, minHeight);
    }

    public void setMinimumSize(int minWidth, int minHeight) {
        if (minWidth < 0 || minHeight < 0) {
            throw new IllegalArgumentException("Spacer dimensions cannot be negative");
        }
        this.minWidth = minWidth;
        this.minHeight = minHeight;
    }

    public int getMinWidth() {
        return minWidth;
    }

    public int getMinHeight() {
        return minHeight;
    }

    @Override
    public void setLabel(String label) {
        if (label != null) {
            throw new IllegalStateException("Spacer cannot have a label");
        }
    }
}
