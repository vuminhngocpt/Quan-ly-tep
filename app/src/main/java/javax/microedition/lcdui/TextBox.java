package javax.microedition.lcdui;

public class TextBox extends Screen {
    public static final int ANY = 0;
    public static final int EMAILADDR = 1;
    public static final int NUMERIC = 2;
    public static final int PHONENUMBER = 3;
    public static final int URL = 4;
    public static final int DECIMAL = 5;
    public static final int PASSWORD = 0x10000;
    public static final int UNEDITABLE = 0x20000;
    public static final int SENSITIVE = 0x40000;
    public static final int NON_PREDICTIVE = 0x80000;
    public static final int INITIAL_CAPS_WORD = 0x100000;
    public static final int INITIAL_CAPS_SENTENCE = 0x200000;

    private String text = "";
    private int maxSize;
    private int constraints;
    private int caretPosition;

    public TextBox(String title, String text, int maxSize, int constraints) {
        setTitle(title);
        this.maxSize = Math.max(1, maxSize);
        this.constraints = constraints;
        setString(text);
    }

    public String getString() {
        return text;
    }

    public void setString(String text) {
        if (text == null) {
            this.text = "";
            this.caretPosition = 0;
            return;
        }
        this.text = text.length() > maxSize ? text.substring(0, maxSize) : text;
        this.caretPosition = Math.min(this.text.length(), this.caretPosition >= 0 ? this.text.length() : 0);
    }

    public int getChars(char[] data) {
        if (data == null) {
            throw new NullPointerException("data is null");
        }
        int currentLen = size();
        if (data.length < currentLen) {
            throw new ArrayIndexOutOfBoundsException("target array too small");
        }
        if (currentLen > 0) {
            text.getChars(0, currentLen, data, 0);
        }
        return currentLen;
    }

    public void setChars(char[] data, int offset, int length) {
        if (data == null) {
            setString(null);
            return;
        }
        if (offset < 0 || length < 0 || offset > data.length || length > data.length - offset) {
            throw new IndexOutOfBoundsException("Invalid offset/length");
        }
        setString(new String(data, offset, length));
    }

    public void insert(String src, int position) {
        if (src == null) {
            throw new NullPointerException("src is null");
        }
        String base = text != null ? text : "";
        int pos = Math.max(0, Math.min(position, base.length()));
        String merged = base.substring(0, pos) + src + base.substring(pos);
        if (merged.length() > maxSize) {
            merged = merged.substring(0, maxSize);
        }
        this.text = merged;
        caretPosition = Math.min(pos + src.length(), size());
    }

    public void delete(int offset, int length) {
        String base = text != null ? text : "";
        if (offset < 0 || length < 0 || offset > base.length()) {
            throw new IndexOutOfBoundsException("Invalid offset/length");
        }
        int end = Math.min(base.length(), offset + length);
        this.text = base.substring(0, offset) + base.substring(end);
        this.caretPosition = Math.min(offset, this.text.length());
    }

    public int getMaxSize() {
        return maxSize;
    }

    public int setMaxSize(int maxSize) {
        this.maxSize = Math.max(1, maxSize);
        if (text != null && text.length() > this.maxSize) {
            text = text.substring(0, this.maxSize);
        }
        if (caretPosition > size()) {
            caretPosition = size();
        }
        return this.maxSize;
    }

    public int getConstraints() {
        return constraints;
    }

    public void setConstraints(int constraints) {
        this.constraints = constraints;
    }

    public int size() {
        return text != null ? text.length() : 0;
    }

    public int getCaretPosition() {
        return Math.max(0, Math.min(caretPosition, size()));
    }
}
