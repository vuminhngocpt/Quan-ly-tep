package javax.microedition.amms.control;

import javax.microedition.media.Control;

public interface EffectControl extends Control {
    int SCOPE_LIVE_ONLY = 0;
    int SCOPE_RECORD_ONLY = 1;
    int SCOPE_LIVE_AND_RECORD = 2;

    void setEnabled(boolean enable);

    boolean isEnabled();

    void setScope(int scope) throws IllegalArgumentException;

    int getScope();

    void setPreset(String preset);

    String getPreset();

    String[] getPresetNames();
}
