package javax.microedition.io;

import java.io.IOException;

public class ConnectionClosedException extends IOException {
    public ConnectionClosedException() {
        super();
    }

    public ConnectionClosedException(String message) {
        super(message);
    }
}
