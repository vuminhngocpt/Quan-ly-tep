package javax.microedition.lcdui;

public class Gauge extends Item {
    public static final int INDEFINITE = -1;
    public static final int CONTINUOUS_IDLE = 0;
    public static final int INCREMENTAL_IDLE = 1;
    public static final int CONTINUOUS_RUNNING = 2;
    public static final int INCREMENTAL_UPDATING = 3;

    private int value;
    private int maxValue;
    private boolean interactive;

    public Gauge(String label, boolean interactive, int maxValue, int initialValue) {
        setLabel(label);
        this.interactive = interactive;
        setMaxValue(maxValue);
        setValue(initialValue);
    }

    public int getValue() {
        return value;
    }

    public void setValue(int value) {
        if (maxValue == INDEFINITE) {
            this.value = value;
            return;
        }
        if (value < 0) {
            this.value = 0;
        } else if (value > maxValue) {
            this.value = maxValue;
        } else {
            this.value = value;
        }
    }

    public int getMaxValue() {
        return maxValue;
    }

    public void setMaxValue(int maxValue) {
        if (maxValue < 0 && maxValue != INDEFINITE) {
            throw new IllegalArgumentException("Invalid maxValue: " + maxValue);
        }
        this.maxValue = maxValue;
        if (maxValue != INDEFINITE && value > maxValue) {
            value = maxValue;
        }
    }

    public boolean isInteractive() {
        return interactive;
    }
}
