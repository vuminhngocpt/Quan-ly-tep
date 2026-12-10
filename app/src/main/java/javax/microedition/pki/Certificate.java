package javax.microedition.pki;

public interface Certificate {
    String getSubject();

    String getIssuer();

    String getType();

    String getVersion();

    String getSerialNumber();

    String getSigAlgName();

    long getNotBefore();

    long getNotAfter();
}
