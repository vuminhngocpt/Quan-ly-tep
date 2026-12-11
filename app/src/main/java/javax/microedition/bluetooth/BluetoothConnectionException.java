package javax.microedition.bluetooth;

import java.io.IOException;

public class BluetoothConnectionException extends IOException {
    private static final long serialVersionUID = 1L;

    public static final int UNKNOWN_PSSM = 1;
    public static final int SECURITY_BLOCK = 2;
    public static final int NO_RESOURCES = 3;
    public static final int FAILED_NOINFO = 4;
    public static final int TIMEOUT = 5;
    public static final int UNACCEPTABLE_PARAMS = 6;

    private final int errorCode;

    public BluetoothConnectionException(int error) {
        super("Bluetooth connection error: " + error);
        this.errorCode = error;
    }

    public BluetoothConnectionException(int error, String msg) {
        super(msg);
        this.errorCode = error;
    }

    public int getStatus() {
        return errorCode;
    }
}
