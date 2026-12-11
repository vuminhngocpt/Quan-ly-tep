package javax.microedition.obex;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public interface HeaderSet {
    int COUNT = 0xC0;
    int NAME = 0x01;
    int TYPE = 0x42;
    int LENGTH = 0xC3;
    int TIME_ISO_8601 = 0x44;
    int TIME_4_BYTE = 0xC4;
    int DESCRIPTION = 0x05;
    int TARGET = 0x46;
    int HTTP = 0x47;
    int WHO = 0x4A;
    int OBJECT_CLASS = 0x4F;
    int APPLICATION_PARAMETER = 0x4C;

    void setHeader(int headerID, Object headerValue);

    Object getHeader(int headerID) throws IOException;

    int[] getHeaderList() throws IOException;

    void createAuthenticationChallenge(String realm, boolean isUserIDRequired, boolean isFullAccess);

    int getResponseCode() throws IOException;

    final class Impl implements HeaderSet {
        private final Map<Integer, Object> headers = new HashMap<Integer, Object>();
        private int responseCode = ResponseCodes.OBEX_HTTP_OK;

        @Override
        public void setHeader(int headerID, Object headerValue) {
            if (headerID < 0 || headerID > 0xFF) {
                throw new IllegalArgumentException("Invalid headerID: " + headerID);
            }
            if (headerValue == null) {
                headers.remove(Integer.valueOf(headerID));
            } else {
                headers.put(Integer.valueOf(headerID), headerValue);
            }
        }

        @Override
        public Object getHeader(int headerID) {
            return headers.get(Integer.valueOf(headerID));
        }

        @Override
        public int[] getHeaderList() {
            int[] ids = new int[headers.size()];
            int i = 0;
            for (Integer key : headers.keySet()) {
                ids[i++] = key.intValue();
            }
            return ids;
        }

        @Override
        public void createAuthenticationChallenge(String realm, boolean isUserIDRequired, boolean isFullAccess) {
        }

        @Override
        public int getResponseCode() {
            return responseCode;
        }

        public void setResponseCode(int code) {
            this.responseCode = code;
        }
    }
}
