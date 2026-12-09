package javax.microedition.lcdui;

import java.util.Date;
import java.util.TimeZone;

public class DateField extends Item {
    public static final int DATE = 1;
    public static final int TIME = 2;
    public static final int DATE_TIME = 3;

    private Date date;
    private int inputMode;
    private TimeZone timeZone;

    public DateField(String label, int mode) {
        this(label, mode, null);
    }

    public DateField(String label, int mode, TimeZone timeZone) {
        super(label);
        setInputMode(mode);
        this.timeZone = (timeZone != null) ? timeZone : TimeZone.getDefault();
        this.date = null;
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
        if (mode != DATE && mode != TIME && mode != DATE_TIME) {
            throw new IllegalArgumentException("Invalid input mode: " + mode);
        }
        this.inputMode = mode;
    }

    public TimeZone getTimeZone() {
        return timeZone;
    }
}
