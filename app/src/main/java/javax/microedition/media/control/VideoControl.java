package javax.microedition.media.control;

import javax.microedition.media.Control;
import javax.microedition.media.MediaException;

public interface VideoControl extends Control {
    int USE_GUI_PRIMITIVE = 0;
    int USE_DIRECT_VIDEO = 1;

    Object initDisplayMode(int mode, Object arg);

    void setDisplayLocation(int x, int y);

    int getDisplayX();

    int getDisplayY();

    int getDisplayWidth();

    int getDisplayHeight();

    void setDisplaySize(int width, int height) throws MediaException;

    int getSourceWidth();

    int getSourceHeight();

    void setVisible(boolean visible);

    boolean isVisible();

    void setDisplayFullScreen(boolean fullScreenMode) throws MediaException;

    byte[] getSnapshot(String imageType) throws MediaException;
}
