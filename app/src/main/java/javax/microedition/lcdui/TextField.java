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

    private String text;
    private int maxSize;
    private int constraints;

    public TextField(String label, String text, int maxSize, int constraints) {
        super(label);
        this.text = text != null ? text : "";
        this.maxSize = Math.max(0, maxSize);
        this.constraints = constraints;
    }

    public String getString() {
        return text;
    }

    public void setString(String text) {
        String val = text != null ? text : "";
        if (maxSize > 0 && val.length() > maxSize) {
            val = val.substring(0, maxSize);
        }
        this.text = val;
    }

    public int getMaxSize() {
        return maxSize;
    }

    public int setMaxSize(int maxSize) {
        this.maxSize = Math.max(0, maxSize);
        if (this.maxSize > 0 && text.length() > this.maxSize) {
            text = text.substring(0, this.maxSize);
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
