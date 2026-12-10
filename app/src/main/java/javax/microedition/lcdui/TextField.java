package javax.microedition.lcdui;

public class TextField extends Item {
    public static final int ANY = 0;
    public static final int EMAILADDR = 1;
    public static final int PHONENUMBER = 2;
    public static final int URL = 3;
    public static final int DECIMAL = 4;
    public static final int NUMERIC = 5;
    public static final int PASSWORD = 65536;
    public static final int UNEDITABLE = 131072;
    public static final int SENSITIVE = 262144;
    public static final int NON_PREDICTIVE = 524288;
    public static final int INITIAL_CAPS_WORD = 1048576;
    public static final int INITIAL_CAPS_SENTENCE = 2097152;

    private volatile String text;
    private volatile int maxSize;
    private volatile int constraints;

    public TextField(String label, String text, int maxSize, int constraints) {
        super(label);
        if (maxSize <= 0) {
            throw new IllegalArgumentException("maxSize must be greater than 0");
        }
        this.maxSize = maxSize;
        this.constraints = constraints;
        String initial = text != null ? text : "";
        this.text = initial.length() > maxSize ? initial.substring(0, maxSize) : initial;
    }

    public String getString() {
        return text;
    }

    public String getText() {
        return text;
    }

    public void setString(String text) {
        String val = text != null ? text : "";
        int limit = this.maxSize;
        if (limit > 0 && val.length() > limit) {
            val = val.substring(0, limit);
        }
        this.text = val;
    }

    public int getMaxSize() {
        return maxSize;
    }

    public int setMaxSize(int maxSize) {
        if (maxSize <= 0) {
            throw new IllegalArgumentException("maxSize must be greater than 0");
        }
        this.maxSize = maxSize;
        String current = this.text;
        if (current != null && current.length() > maxSize) {
            this.text = current.substring(0, maxSize);
        }
        return this.maxSize;
    }

    public void setConstraints(int constraints) {
        this.constraints = constraints;
    }

    public int getConstraints() {
        return constraints;
    }
}
