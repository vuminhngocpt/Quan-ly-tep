package javax.microedition.lcdui;

public class Alert extends Screen {
    public static final int FOREVER = -2;

    private String stringText;
    private Image alertImage;
    private AlertType type;
    private int timeout = FOREVER;
    private Object indicator;

    public Alert(String title) {
        this(title, null, null, AlertType.INFO);
    }

    public Alert(String title, String alertText, Image alertImage, AlertType alertType) {
        setTitle(title);
        this.stringText = alertText;
        this.alertImage = alertImage;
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
        requestRepaintIfCurrent();
    }

    public String getString() {
        return stringText;
    }

    public void setString(String str) {
        this.stringText = str;
        requestRepaintIfCurrent();
    }

    public void setString(String str, Image image, AlertType type) {
        this.stringText = str;
        this.alertImage = image;
        if (type != null) {
            this.type = type;
        }
        requestRepaintIfCurrent();
    }

    public Image getImage() {
        return alertImage;
    }

    public void setImage(Image img) {
        this.alertImage = img;
        requestRepaintIfCurrent();
    }

    public void setIndicator(Object indicator) {
        this.indicator = indicator;
        requestRepaintIfCurrent();
    }

    public Object getIndicator() {
        return indicator;
    }

    private void requestRepaintIfCurrent() {
        Display display = Display.getActiveDisplay();
        if (display != null && display.getCurrent() == this) {
            display.renderDisplayable(this);
        }
    }
}
