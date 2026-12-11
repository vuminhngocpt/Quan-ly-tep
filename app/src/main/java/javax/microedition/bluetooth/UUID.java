package javax.microedition.bluetooth;

import java.util.Locale;

public class UUID {
    private final String uuidValue;

    public UUID(long uuidValue) {
        if (uuidValue < 0L || uuidValue > 0x00000000FFFFFFFFL) {
            throw new IllegalArgumentException("16/32-bit UUID out of range");
        }
        String hex = Long.toHexString(uuidValue).toUpperCase(Locale.US);
        while (hex.length() < 8) {
            hex = "0" + hex;
        }
        this.uuidValue = hex + "00001000800000805F9B34FB";
    }

    public UUID(String uuidValue, boolean shortUUID) {
        if (uuidValue == null) {
            throw new NullPointerException("uuidValue must not be null");
        }
        String clean = uuidValue.replace("-", "").trim().toUpperCase(Locale.US);
        if (shortUUID) {
            if (clean.length() == 0 || clean.length() > 8) {
                throw new IllegalArgumentException("Invalid short UUID: " + uuidValue);
            }
            StringBuilder sb = new StringBuilder(clean);
            while (sb.length() < 8) {
                sb.insert(0, '0');
            }
            sb.append("00001000800000805F9B34FB");
            this.uuidValue = sb.toString();
        } else {
            if (clean.length() != 32) {
                throw new IllegalArgumentException("Invalid 128-bit UUID: " + uuidValue);
            }
            this.uuidValue = clean;
        }
    }

    @Override
    public String toString() {
        return uuidValue;
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof UUID)) {
            return false;
        }
        return uuidValue.equals(((UUID) obj).uuidValue);
    }

    @Override
    public int hashCode() {
        return uuidValue.hashCode();
    }
}
