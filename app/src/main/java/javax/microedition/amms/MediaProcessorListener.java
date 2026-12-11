package javax.microedition.amms;

public interface MediaProcessorListener {
    String STARTED = "started";
    String STOPPED = "stopped";
    String ABORTED = "aborted";
    String COMPLETED = "completed";
    String ERROR = "error";

    void mediaProcessorUpdate(MediaProcessor processor, String eventType, Object eventData);
}
