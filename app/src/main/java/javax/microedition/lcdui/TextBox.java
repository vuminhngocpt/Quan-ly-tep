package javax.microedition.lcdui;

public class TextBox extends Screen {
    private String text;
    private int maxSize;
    private int constraints;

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
            return;
        }
        this.text = text.length() > maxSize ? text.substring(0, maxSize) : text;
    }

    public int getMaxSize() {
        return maxSize;
    }

    public int setMaxSize(int maxSize) {
        this.maxSize = Math.max(1, maxSize);
        if (text != null && text.length() > this.maxSize) {
            text = text.substring(0, this.maxSize);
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
}
