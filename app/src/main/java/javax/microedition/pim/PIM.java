package javax.microedition.pim;

import java.util.Enumeration;
import java.util.Vector;

public abstract class PIM {
    public static final int CONTACT_LIST = 1;
    public static final int EVENT_LIST = 2;
    public static final int TODO_LIST = 3;

    public static final int READ_ONLY = 1;
    public static final int WRITE_ONLY = 2;
    public static final int READ_WRITE = 3;

    private static PIM instance;

    protected PIM() {
    }

    public static synchronized PIM getInstance() {
        if (instance == null) {
            instance = new DefaultPIM();
        }
        return instance;
    }

    public static synchronized void setInstance(PIM pimInstance) {
        instance = pimInstance;
    }

    public abstract PIMList openPIMList(int pimListType, int mode) throws PIMException;

    public abstract PIMList openPIMList(int pimListType, int mode, String name) throws PIMException;

    public abstract String[] listPIMLists(int pimListType);

    public abstract PIMItem[] fromSerialFormat(java.io.InputStream is, String enc)
            throws PIMException, java.io.UnsupportedEncodingException;

    public abstract void toSerialFormat(PIMItem item, java.io.OutputStream os, String enc, String dataFormat)
            throws PIMException, java.io.UnsupportedEncodingException;

    public abstract String[] supportedSerialFormats(int pimListType);

    public abstract String[] supportedDataTypes(int pimListType);

    private static final class DefaultPIM extends PIM {
        @Override
        public PIMList openPIMList(int pimListType, int mode) throws PIMException {
            throw new PIMException("PIM list not available in stub implementation", PIMException.FEATURE_NOT_SUPPORTED);
        }

        @Override
        public PIMList openPIMList(int pimListType, int mode, String name) throws PIMException {
            throw new PIMException("PIM list not available in stub implementation", PIMException.FEATURE_NOT_SUPPORTED);
        }

        @Override
        public String[] listPIMLists(int pimListType) {
            return new String[0];
        }

        @Override
        public PIMItem[] fromSerialFormat(java.io.InputStream is, String enc) throws PIMException {
            throw new PIMException("Serial format import not supported", PIMException.FEATURE_NOT_SUPPORTED);
        }

        @Override
        public void toSerialFormat(PIMItem item, java.io.OutputStream os, String enc, String dataFormat)
                throws PIMException {
            throw new PIMException("Serial format export not supported", PIMException.FEATURE_NOT_SUPPORTED);
        }

        @Override
        public String[] supportedSerialFormats(int pimListType) {
            return new String[0];
        }

        @Override
        public String[] supportedDataTypes(int pimListType) {
            return new String[0];
        }
    }
}
