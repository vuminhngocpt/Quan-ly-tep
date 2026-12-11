package javax.microedition.bluetooth;

import java.io.IOException;
import javax.microedition.io.Connection;

public class RemoteDevice {
    private final String address;
    private String friendlyName;

    protected RemoteDevice(String address) {
        if (address == null || address.trim().length() == 0) {
            throw new IllegalArgumentException("address must not be empty");
        }
        this.address = address.trim().toUpperCase();
    }

    public String getBluetoothAddress() {
        return address;
    }

    public String getFriendlyName(boolean alwaysAsk) throws IOException {
        return friendlyName;
    }

    public void setFriendlyName(String name) {
        this.friendlyName = name;
    }

    public boolean isTrustedDevice() {
        return false;
    }

    public boolean isAuthenticated() {
        return false;
    }

    public boolean isEncrypted() {
        return false;
    }

    public boolean authenticate() throws IOException {
        return false;
    }

    public boolean authorize(Connection conn) throws IOException {
        return false;
    }

    public boolean encrypt(Connection conn, boolean on) throws IOException {
        return false;
    }

    public static RemoteDevice getRemoteDevice(Connection conn) {
        return null;
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof RemoteDevice)) {
            return false;
        }
        return address.equals(((RemoteDevice) obj).address);
    }

    @Override
    public int hashCode() {
        return address.hashCode();
    }
}
