package javax.microedition.bluetooth;

public class DiscoveryAgent {
    public static final int NOT_DISCOVERABLE = 0;
    public static final int GIAC = 0x9E8B33;
    public static final int LIAC = 0x9E8B00;
    public static final int CACHED = 0;
    public static final int PREKNOWN = 1;

    protected DiscoveryAgent() {
    }

    public RemoteDevice[] retrieveDevices(int option) {
        return null;
    }

    public boolean startInquiry(int accessCode, DiscoveryListener listener) throws BluetoothStateException {
        if (listener == null) {
            throw new NullPointerException("listener must not be null");
        }
        throw new BluetoothStateException("Bluetooth inquiry not available");
    }

    public boolean cancelInquiry(DiscoveryListener listener) {
        return false;
    }

    public int searchServices(int[] attrSet, UUID[] uuidSet, RemoteDevice btDev, DiscoveryListener discListener)
            throws BluetoothStateException {
        if (uuidSet == null || btDev == null || discListener == null) {
            throw new NullPointerException("Arguments must not be null");
        }
        throw new BluetoothStateException("Bluetooth service search not available");
    }

    public boolean cancelServiceSearch(int transID) {
        return false;
    }

    public String selectService(UUID uuid, int security, boolean master) throws BluetoothStateException {
        if (uuid == null) {
            throw new NullPointerException("uuid must not be null");
        }
        throw new BluetoothStateException("Bluetooth selectService not available");
    }
}
