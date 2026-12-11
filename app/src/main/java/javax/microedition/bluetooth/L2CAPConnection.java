package javax.microedition.bluetooth;

import java.io.IOException;
import javax.microedition.io.Connection;

public interface L2CAPConnection extends Connection {
    int DEFAULT_MTU = 672;
    int MINIMUM_MTU = 48;

    int getTransmitMTU() throws IOException;

    int getReceiveMTU() throws IOException;

    boolean ready() throws IOException;

    int receive(byte[] inBuf) throws IOException;

    void send(byte[] outBuf) throws IOException;
}
