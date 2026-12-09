package javax.microedition.media.control;

import javax.microedition.media.Control;

public interface VolumeControl extends Control {
    int setMute(boolean mute);

    boolean isMuted();

    int setLevel(int level);

    int getLevel();
}
