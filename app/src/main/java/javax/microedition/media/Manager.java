package javax.microedition.media;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public final class Manager {
    public static final String TONE_DEVICE_LOCATOR = "device://tone";
    public static final String MIDI_DEVICE_LOCATOR = "device://midi";

    private static final TimeBase SYSTEM_TIME_BASE = new TimeBase() {
        @Override
        public long getTime() {
            return System.currentTimeMillis() * 1000L;
        }
    };

    private Manager() {
    }

    public static String[] getSupportedContentTypes(String protocol) {
        return new String[] {
            "audio/mpeg",
            "audio/mp3",
            "audio/x-wav",
            "audio/amr",
            "audio/midi"
        };
    }

    public static String[] getSupportedProtocols(String contentType) {
        return new String[] { "file", "http", "resource" };
    }

    public static Player createPlayer(String locator) throws IOException, MediaException {
        return new StubPlayer(locator != null ? locator : "", "audio/mpeg");
    }

    public static Player createPlayer(InputStream stream, String type) throws IOException, MediaException {
        return new StubPlayer("stream", type != null ? type : "audio/mpeg");
    }

    public static void playTone(int note, int duration, int volume) throws MediaException {
    }

    public static TimeBase getSystemTimeBase() {
        return SYSTEM_TIME_BASE;
    }

    private static final class StubPlayer implements Player {
        private final String locator;
        private final String contentType;
        private final List<PlayerListener> listeners = new ArrayList<PlayerListener>();
        private int state = UNREALIZED;
        private long mediaTime = 0L;
        private int loopCount = 1;
        private TimeBase timeBase = SYSTEM_TIME_BASE;

        StubPlayer(String locator, String contentType) {
            this.locator = locator;
            this.contentType = contentType;
        }

        @Override
        public void realize() throws MediaException {
            ensureNotClosed();
            if (state == UNREALIZED) {
                state = REALIZED;
            }
        }

        @Override
        public void prefetch() throws MediaException {
            ensureNotClosed();
            if (state == UNREALIZED) {
                realize();
            }
            if (state == REALIZED) {
                state = PREFETCHED;
            }
        }

        @Override
        public void start() throws MediaException {
            ensureNotClosed();
            if (state < PREFETCHED) {
                prefetch();
            }
            if (state != STARTED) {
                state = STARTED;
                notifyListeners(PlayerListener.STARTED, Long.valueOf(mediaTime));
            }
        }

        @Override
        public void stop() throws MediaException {
            ensureNotClosed();
            if (state == STARTED) {
                state = PREFETCHED;
                notifyListeners(PlayerListener.STOPPED, Long.valueOf(mediaTime));
            }
        }

        @Override
        public void deallocate() {
            if (state == CLOSED) return;
            if (state == STARTED) {
                state = PREFETCHED;
            }
            if (state == PREFETCHED) {
                state = REALIZED;
            }
        }

        @Override
        public void close() {
            if (state == CLOSED) return;
            state = CLOSED;
            notifyListeners(PlayerListener.CLOSED, Long.valueOf(mediaTime));
            listeners.clear();
        }

        @Override
        public void setTimeBase(TimeBase master) throws MediaException {
            ensureNotClosed();
            if (master != null) {
                this.timeBase = master;
            }
        }

        @Override
        public TimeBase getTimeBase() {
            return timeBase;
        }

        @Override
        public long setMediaTime(long now) throws MediaException {
            ensureNotClosed();
            this.mediaTime = Math.max(0L, now);
            return this.mediaTime;
        }

        @Override
        public long getMediaTime() {
            return state == CLOSED ? TIME_UNKNOWN : mediaTime;
        }

        @Override
        public int getState() {
            return state;
        }

        @Override
        public long getDuration() {
            return TIME_UNKNOWN;
        }

        @Override
        public void setLoopCount(int count) {
            this.loopCount = count;
        }

        @Override
        public void addPlayerListener(PlayerListener playerListener) {
            if (playerListener != null && !listeners.contains(playerListener)) {
                listeners.add(playerListener);
            }
        }

        @Override
        public void removePlayerListener(PlayerListener playerListener) {
            listeners.remove(playerListener);
        }

        @Override
        public String getContentType() {
            return contentType;
        }

        @Override
        public Control[] getControls() {
            return new Control[0];
        }

        @Override
        public Control getControl(String controlType) {
            return null;
        }

        private void ensureNotClosed() throws MediaException {
            if (state == CLOSED) {
                throw new MediaException("Player is closed: " + locator);
            }
        }

        private void notifyListeners(String event, Object data) {
            for (PlayerListener listener : new ArrayList<PlayerListener>(listeners)) {
                listener.playerUpdate(this, event, data);
            }
        }
    }
}
