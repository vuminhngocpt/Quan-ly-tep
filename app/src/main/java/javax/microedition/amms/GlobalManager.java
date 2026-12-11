package javax.microedition.amms;

import javax.microedition.media.Control;
import javax.microedition.media.MediaException;

public class GlobalManager {
    private static final Control[] EMPTY_CONTROLS = new Control[0];

    private GlobalManager() {
    }

    public static Control[] getControls() {
        return EMPTY_CONTROLS.clone();
    }

    public static Control getControl(String type) {
        return null;
    }

    public static String[] getSupportedControls() {
        return new String[0];
    }

    public static String[] getSupportedMediaTypes() {
        return new String[0];
    }

    public static String[] getSupportedProtocols(String mediaType) {
        return new String[0];
    }

    public static void playTone(int note, int duration, int volume) throws MediaException {
        javax.microedition.media.Manager.playTone(note, duration, volume);
    }
}
