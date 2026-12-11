package javax.microedition.obex;

import java.io.IOException;
import javax.microedition.io.Connection;

public interface ClientSession extends Connection {
    HeaderSet createHeaderSet();

    void setAuthenticator(Object auth);

    HeaderSet connect(HeaderSet headers) throws IOException;

    HeaderSet disconnect(HeaderSet headers) throws IOException;

    HeaderSet setPath(HeaderSet headers, boolean backup, boolean create) throws IOException;

    Operation get(HeaderSet headers) throws IOException;

    Operation put(HeaderSet headers) throws IOException;

    HeaderSet delete(HeaderSet headers) throws IOException;
}
