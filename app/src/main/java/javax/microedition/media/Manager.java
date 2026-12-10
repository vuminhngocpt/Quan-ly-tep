package javax.microedition.media;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        return new String[] { "file", "http", "https", "resource" };
    }

    public static Player createPlayer(String locator) throws IOException, MediaException {
        String safeLocator = locator != null ? locator : "";
        return new StubPlayer(safeLocator, inferContentType(safeLocator));
    }

    public static Player createPlayer(InputStream stream, String type) throws IOException, MediaException {
        if (stream == null) {
            throw new IllegalArgumentException("InputStream must not be null");
        }
        return new StubPlayer("stream", type != null && !type.trim().isEmpty() ? type.trim() : "audio/mpeg");
    }

    public static void playTone(int note, int duration, int volume) throws MediaException {
    }

    public static TimeBase getSystemTimeBase() {
        return SYSTEM_TIME_BASE;
    }

    private static String inferContentType(String locator) {
        String lower = locator.toLowerCase(Locale.US);
        int queryIdx = lower.indexOf('?');
        if (queryIdx >= 0) {
            lower = lower.substring(0, queryIdx);
        }
        if (lower.endsWith(".wav")) {
            return "audio/x-wav";
        }
        if (lower.endsWith(".amr")) {
            return "audio/amr";
        }
        if (lower.endsWith(".mid") || lower.endsWith(".midi")) {
            return "audio/midi";
        }
        return "audio/mpeg";
    }

    private static final class StubPlayer implements Player {
        private final String locator;
        private final String contentType;
        private final List<PlayerListener> listeners = new ArrayList<PlayerListener>();

        private volatile int state = UNREALIZED;
        private volatile long mediaTime = 0L;
        private volatile int loopCount = 1;
        private volatile TimeBase timeBase = SYSTEM_TIME_BASE;

        StubPlayer(String locator, String contentType) {
            this.locator = locator;
            this.contentType = contentType;
        }

        @Override
        public void realize() throws MediaException {
            synchronized (this) {
                ensureNotClosedLocked();
                if (state == UNREALIZED) {
                    state = REALIZED;
                }
            }
        }

        @Override
        public void prefetch() throws MediaException {
            List<PlayerListener> snapshot = null;
            long currentTime;
            synchronized (this) {
                ensureNotClosedLocked();
                if (state == UNREALIZED) {
                    state = REALIZED;
                }
                if (state == REALIZED) {
                    state = PREFETCHED;
                    currentTime = mediaTime;
                    snapshot = new ArrayList<PlayerListener>(listeners);
                } else {
                    currentTime = mediaTime;
                }
            }
            if (snapshot != null) {
                notifyListeners(snapshot, PlayerListener.PREFETCHED, Long.valueOf(currentTime));
            }
        }

        @Override
        public void start() throws MediaException {
            List<PlayerListener> snapshot;
            long currentTime;
            synchronized (this) {
                ensureNotClosedLocked();
                if (state < PREFETCHED) {
                    if (state == UNREALIZED) {
                        state = REALIZED;
                    }
                    if (state == REALIZED) {
                        state = PREFETCHED;
                    }
                }
                if (state == STARTED) {
                    return;
                }
                state = STARTED;
                currentTime = mediaTime;
                snapshot = new ArrayList<PlayerListener>(listeners);
            }
            notifyListeners(snapshot, PlayerListener.STARTED, Long.valueOf(currentTime));
        }

        @Override
        public void stop() throws MediaException {
            List<PlayerListener> snapshot = null;
            long currentTime;
            synchronized (this) {
                ensureNotClosedLocked();
                currentTime = mediaTime;
                if (state == STARTED) {
                    state = PREFETCHED;
                    snapshot = new ArrayList<PlayerListener>(listeners);
                }
            }
            if (snapshot != null) {
                notifyListeners(snapshot, PlayerListener.STOPPED, Long.valueOf(currentTime));
            }
        }

        @Override
        public void deallocate() {
            synchronized (this) {
                if (state == CLOSED) {
                    return;
                }
                if (state == STARTED) {
                    state = PREFETCHED;
                }
                if (state == PREFETCHED) {
                    state = REALIZED;
                }
            }
        }

        @Override
        public void close() {
            List<PlayerListener> snapshot;
            long currentTime;
            synchronized (this) {
                if (state == CLOSED) {
                    return;
                }
                state = CLOSED;
                currentTime = mediaTime;
                snapshot = new ArrayList<PlayerListener>(listeners);
                listeners.clear();
            }
            notifyListeners(snapshot, PlayerListener.CLOSED, Long.valueOf(currentTime));
        }

        @Override
        public void setTimeBase(TimeBase master) throws MediaException {
            synchronized (this) {
                ensureNotClosedLocked();
                if (master != null) {
                    this.timeBase = master;
                }
            }
        }

        @Override
        public TimeBase getTimeBase() {
            return timeBase;
        }

        @Override
        public long setMediaTime(long now) throws MediaException {
            synchronized (this) {
                ensureNotClosedLocked();
                this.mediaTime = Math.max(0L, now);
                return this.mediaTime;
            }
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
            if (count == 0) {
                throw new IllegalArgumentException("Loop count must not be 0");
            }
            this.loopCount = count;
        }

        @Override
        public void addPlayerListener(PlayerListener playerListener) {
            if (playerListener == null) {
                return;
            }
            synchronized (this) {
                if (!listeners.contains(playerListener)) {
                    listeners.add(playerListener);
                }
            }
        }

        @Override
        public void removePlayerListener(PlayerListener playerListener) {
            if (playerListener == null) {
                return;
            }
            synchronized (this) {
                listeners.remove(playerListener);
            }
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

        private void ensureNotClosedLocked() throws MediaException {
            if (state == CLOSED) {
                throw new MediaException("Player is closed: " + locator);
            }
        }

        private void notifyListeners(List<PlayerListener> snapshot, String event, Object data) {
            for (PlayerListener listener : snapshot) {
                if (listener != null) {
                    listener.playerUpdate(this, event, data);
                }
            }
        }
    }
}
