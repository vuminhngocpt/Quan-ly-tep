package javax.microedition.pim;

public class PIMException extends Exception {
    private static final long serialVersionUID = 1L;

    public static final int GENERAL_ERROR = 0;
    public static final int FEATURE_NOT_SUPPORTED = 1;
    public static final int INCOMPATIBLE_FORMAT = 2;
    public static final int MAX_CATEGORIES_EXCEEDED = 3;
    public static final int UPDATE_ERROR = 4;
    public static final int UNSUPPORTED_VERSION = 5;

    private final int reason;

    public PIMException() {
        super();
        this.reason = GENERAL_ERROR;
    }

    public PIMException(String detailMessage) {
        super(detailMessage);
        this.reason = GENERAL_ERROR;
    }

    public PIMException(String detailMessage, int reason) {
        super(detailMessage);
        this.reason = reason;
    }

    public int getReason() {
        return reason;
    }
}
