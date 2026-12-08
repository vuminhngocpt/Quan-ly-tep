package javax.microedition.midlet;

public abstract class MIDlet {
    private final Object lifecycleLock = new Object();
    private volatile boolean destroyed = false;
    private volatile boolean paused = false;

    protected MIDlet() {
    }

    protected abstract void startApp() throws MIDletStateChangeException;

    protected void pauseApp() {
    }

    protected abstract void destroyApp(boolean unconditional) throws MIDletStateChangeException;

    public final void notifyDestroyed() {
        synchronized (lifecycleLock) {
            if (destroyed) {
                return;
            }
            destroyed = true;
            paused = false;
        }
    }

    public final void notifyPaused() {
        synchronized (lifecycleLock) {
            if (destroyed || paused) {
                return;
            }
            paused = true;
        }
        try {
            pauseApp();
        } catch (Throwable ignored) {
        }
    }

    public final void resumeRequest() {
        synchronized (lifecycleLock) {
            if (destroyed || !paused) {
                return;
            }
            paused = false;
        }
        try {
            startApp();
        } catch (Throwable ignored) {
        }
    }

    public final String getAppProperty(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        String prop = System.getProperty(key);
        if (prop != null) {
            return prop;
        }
        return System.getenv(key);
    }

    public final boolean isDestroyed() {
        return destroyed;
    }

    public final boolean isPaused() {
        return paused;
    }

    public boolean platformRequest(String URL) throws javax.microedition.io.ConnectionNotFoundException {
        if (URL == null || URL.trim().isEmpty()) {
            throw new javax.microedition.io.ConnectionNotFoundException("Empty URL");
        }
        return false;
    }
}
