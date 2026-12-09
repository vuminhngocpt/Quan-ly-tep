package javax.microedition.lcdui;

import java.util.Date;

public class DateField extends Item {
    public static final int DATE = 1;
    public static final int TIME = 2;
    public static final int DATE_TIME = 3;

    private Date date;
    private int inputMode;

    public DateField(String label, int mode) {
        setLabel(label);
        this.inputMode = mode;
        this.date = new Date();
    }

    public Date getDate() {
        return date == null ? null : new Date(date.getTime());
    }

    public void setDate(Date date) {
        this.date = date == null ? null : new Date(date.getTime());
    }

    public int getInputMode() {
        return inputMode;
    }

    public void setInputMode(int mode) {
        this.inputMode = mode;
    }
}
