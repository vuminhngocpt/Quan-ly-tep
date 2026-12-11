package javax.microedition.amms;

import javax.microedition.media.Controllable;
import javax.microedition.media.MediaException;

public interface MediaProcessor extends Controllable {
    int UNKNOWN = -1;

    void setInput(Object input, String inputType) throws MediaException;

    void setOutput(Object output, String outputType) throws MediaException;

    void start() throws MediaException;

    void stop() throws MediaException;

    void abort();

    int getProgress();

    void addMediaProcessorListener(MediaProcessorListener listener);

    void removeMediaProcessorListener(MediaProcessorListener listener);
}
