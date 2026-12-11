package javax.microedition.bluetooth;

import java.io.IOException;

public interface ServiceRecord {
    int NOAUTHENTICATE_NOENCRYPT = 0;
    int AUTHENTICATE_NOENCRYPT = 1;
    int AUTHENTICATE_ENCRYPT = 2;

    int getAttributeValue(int attrID);

    int[] getAttributeIDs();

    String getConnectionURL(int requiredSecurity, boolean mustBeMaster);

    RemoteDevice getHostDevice();

    void setDeviceServiceClasses(int classes);

    boolean setAttributeValue(int attrID, Object attrValue);
}
