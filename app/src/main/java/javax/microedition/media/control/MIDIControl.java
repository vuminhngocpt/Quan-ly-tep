package javax.microedition.media.control;

import javax.microedition.media.Control;

public interface MIDIControl extends Control {
    int CONTROL_CHANGE_FINE_BANK_SELECT = 32;
    int CONTROL_CHANGE_MODULATION_WHEEL = 1;
    int CONTROL_CHANGE_BREATH = 2;
    int CONTROL_CHANGE_FOOT = 4;
    int CONTROL_CHANGE_PORTAMENTO_TIME = 5;
    int CONTROL_CHANGE_DATA_ENTRY = 6;
    int CONTROL_CHANGE_VOLUME = 7;
    int CONTROL_CHANGE_BALANCE = 8;
    int CONTROL_CHANGE_PAN = 10;
    int CONTROL_CHANGE_EXPRESSION = 11;
    int CONTROL_CHANGE_EFFECT_1 = 12;
    int CONTROL_CHANGE_EFFECT_2 = 13;
    int CONTROL_CHANGE_GENERAL_PURPOSE_1 = 16;
    int CONTROL_CHANGE_GENERAL_PURPOSE_2 = 17;
    int CONTROL_CHANGE_GENERAL_PURPOSE_3 = 18;
    int CONTROL_CHANGE_GENERAL_PURPOSE_4 = 19;
    int CONTROL_CHANGE_SUSTAIN_PEDAL = 64;
    int CONTROL_CHANGE_PORTAMENTO = 65;
    int CONTROL_CHANGE_SOSTENUTO = 66;
    int CONTROL_CHANGE_SOFT_PEDAL = 67;
    int CONTROL_CHANGE_LEGATO_PEDAL = 68;
    int CONTROL_CHANGE_HOLD_2 = 69;
    int CONTROL_CHANGE_VARIATION = 70;
    int CONTROL_CHANGE_TIMBRE = 71;
    int CONTROL_CHANGE_RELEASE_TIME = 72;
    int CONTROL_CHANGE_ATTACK_TIME = 73;
    int CONTROL_CHANGE_BRIGHTNESS = 74;
    int CONTROL_CHANGE_DECAY_TIME = 75;
    int CONTROL_CHANGE_VIBRATO_RATE = 76;
    int CONTROL_CHANGE_VIBRATO_DEPTH = 77;
    int CONTROL_CHANGE_VIBRATO_DELAY = 78;
    int CONTROL_CHANGE_UNDEFINED_1 = 80;
    int CONTROL_CHANGE_UNDEFINED_2 = 81;
    int CONTROL_CHANGE_UNDEFINED_3 = 82;
    int CONTROL_CHANGE_UNDEFINED_4 = 83;
    int CONTROL_CHANGE_REVERB = 91;
    int CONTROL_CHANGE_TREMOLO = 92;
    int CONTROL_CHANGE_CHORUS = 93;
    int CONTROL_CHANGE_CELESTE = 94;
    int CONTROL_CHANGE_PHASER = 95;

    int getChannelVolume(int channel);

    void setChannelVolume(int channel, int volume);

    int[] getProgram(int channel) throws javax.microedition.media.MediaException;

    void setProgram(int channel, int bank, int program);

    void shortMidiEvent(int type, int data1, int data2);

    int longMidiEvent(byte[] data, int offset, int length);
}
