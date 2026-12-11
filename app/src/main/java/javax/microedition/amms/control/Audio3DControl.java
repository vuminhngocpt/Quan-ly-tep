package javax.microedition.amms.control;

import javax.microedition.media.Control;

public interface Audio3DControl extends Control {
    int ATTENUATION_MODEL_NONE = 0;
    int ATTENUATION_MODEL_EXPONENTIAL = 1;
    int ATTENUATION_MODEL_LINEAR = 2;

    void setRolloffFactor(float rolloffFactor, boolean relative);

    float getRolloffFactor();

    void setAttenuationModel(int model);

    int getAttenuationModel();
}
