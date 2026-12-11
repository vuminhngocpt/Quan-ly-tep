package javax.microedition.bluetooth;

import javax.microedition.io.Connection;

public class LocalDevice {
    private static LocalDevice instance;
    private final DiscoveryAgent discoveryAgent = new DiscoveryAgent();
    private String friendlyName = "J2ME-Android";

    private LocalDevice() {
    }

    public static synchronized LocalDevice getLocalDevice() throws BluetoothStateException {
        if (instance == null) {
            instance = new LocalDevice();
        }
        return instance;
    }

    public static boolean isPowerOn() {
        return false;
    }

    public DiscoveryAgent getDiscoveryAgent() {
        return discoveryAgent;
    }

    public String getBluetoothAddress() {
        return "000000000000";
    }

    public String getFriendlyName() {
        return friendlyName;
    }

    public void setFriendlyName(String name) {
        if (name != null) {
            this.friendlyName = name;
        }
    }

    public int getDiscoverable() {
        return DiscoveryAgent.NOT_DISCOVERABLE;
    }

    public boolean setDiscoverable(int mode) throws BluetoothStateException {
        return false;
    }

    public static String getProperty(String property) {
        return null;
    }

    public ServiceRecord getRecord(Connection notifier) {
        return null;
    }

    public boolean updateRecord(ServiceRecord srvRecord) {
        return false;
    }
}
