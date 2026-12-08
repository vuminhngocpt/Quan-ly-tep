package javax.microedition.lcdui;

public class Alert extends Screen {
    public static final int FOREVER = -2;

    private String stringText;
    private AlertType type;
    private int timeout = FOREVER;

    public Alert(String title) {
        this(title, null, null, AlertType.INFO);
    }

    public Alert(String title, String alertText, Image alertImage, AlertType alertType) {
        setTitle(title);
        this.stringText = alertText;
        this.type = alertType != null ? alertType : AlertType.INFO;
    }

    public int getDefaultTimeout() {
        return 3000;
    }

    public int getTimeout() {
        return timeout;
    }

    public void setTimeout(int time) {
        this.timeout = time;
    }

    public AlertType getType() {
        return type;
    }

    public void setType(AlertType type) {
        this.type = type != null ? type : AlertType.INFO;
    }

    public String getString() {
        return stringText;
    }

    public void setString(String str) {
        this.stringText = str;
    }
}
