package javax.microedition.amms.control;

import javax.microedition.media.Control;

public interface EqualizerControl extends Control {
    int getMinBandLevel();

    int getMaxBandLevel();

    void setBandLevel(int level, int band) throws IllegalArgumentException;

    int getBandLevel(int band) throws IllegalArgumentException;

    int getNumberOfBands();

    int getCenterFreq(int band) throws IllegalArgumentException;

    void setEnabled(boolean enable);

    boolean isEnabled();
}
