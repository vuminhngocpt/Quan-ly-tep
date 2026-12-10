package javax.microedition.pki;

import java.io.IOException;

public class CertificateException extends IOException {
    private static final long serialVersionUID = 1L;

    public static final byte BAD_EXTENSIONS = 1;
    public static final byte CERTIFICATE_CHAIN_TOO_LONG = 2;
    public static final byte EXPIRED = 3;
    public static final byte UNAUTHORIZED_INTERMEDIATE_CA = 4;
    public static final byte MISSING_SIGNATURE = 5;
    public static final byte NOT_YET_VALID = 6;
    public static final byte SITUATION_NOT_SAVED = 7;
    public static final byte INAPPROPRIATE_KEY_USAGE = 8;
    public static final byte UNSUPPORTED_PUBLIC_KEY_TYPE = 9;
    public static final byte UNSUPPORTED_SIG_ALG = 10;
    public static final byte UNKNOWN_CA = 11;
    public static final byte MAIN_SIGNATURE_INVALID = 12;
    public static final byte ROOT_CA_EXPIRED = 13;
    public static final byte ROOT_CA_INVALID = 14;
    public static final byte UNTRUSTED_ROOT_CA = 15;
    public static final byte CERT_CHAIN_NOT_YET_VALID = 16;

    private final Certificate certificate;
    private final byte reason;

    public CertificateException(Certificate certificate, byte reason) {
        super("Certificate error (reason=" + reason + ")");
        this.certificate = certificate;
        this.reason = reason;
    }

    public CertificateException(String message, Certificate certificate, byte reason) {
        super(message);
        this.certificate = certificate;
        this.reason = reason;
    }

    public Certificate getCertificate() {
        return certificate;
    }

    public byte getReason() {
        return reason;
    }
}
