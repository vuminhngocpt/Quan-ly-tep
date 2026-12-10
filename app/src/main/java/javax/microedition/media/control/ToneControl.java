package javax.microedition.media.control;

import javax.microedition.media.Control;

public interface ToneControl extends Control {
    byte VERSION = 1;
    byte TEMPO = -2;
    byte RESOLUTION = -3;
    byte BLOCK_START = -4;
    byte BLOCK_END = -5;
    byte PLAY_BLOCK = -6;
    byte SET_VOLUME = -7;
    byte REPEAT = -8;

    byte C4 = 60;
    byte D4 = 62;
    byte E4 = 64;
    byte F4 = 65;
    byte G4 = 67;
    byte A4 = 69;
    byte B4 = 71;
    byte SILENCE = -1;

    void setSequence(byte[] sequence);
}
