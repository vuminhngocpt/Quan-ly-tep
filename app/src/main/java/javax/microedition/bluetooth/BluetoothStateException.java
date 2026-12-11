package javax.microedition.bluetooth;

import java.io.IOException;

public class BluetoothStateException extends IOException {
    private static final long serialVersionUID = 1L;

    public static final int ON_ERR = 1;
    public static final int OFF_ERR = 2;
    public static final int ALREADY_ON = 3;
    public static final int ALREADY_OFF = 4;
    public static final int BLUETOOTH_NOT_AVAILABLE = 5;
    public static final int BLUETOOTH_NOT_ALLOWED = 6;

    public BluetoothStateException() {
        super();
    }

    public BluetoothStateException(String msg) {
        super(msg);
    }
}
