package javax.microedition.midlet;

public abstract class MIDlet {
    private volatile boolean destroyed = false;
    private volatile boolean paused = false;

    protected MIDlet() {
    }

    protected abstract void startApp() throws MIDletStateChangeException;

    protected void pauseApp() {
    }

    protected abstract void destroyApp(boolean unconditional) throws MIDletStateChangeException;

    public final void notifyDestroyed() {
        if (destroyed) {
            return;
        }
        destroyed = true;
        paused = false;
        try {
            destroyApp(true);
        } catch (Throwable ignored) {
        }
    }

    public final void notifyPaused() {
        if (destroyed || paused) {
            return;
        }
        paused = true;
        try {
            pauseApp();
        } catch (Throwable ignored) {
        }
    }

    public final void resumeRequest() {
        if (destroyed || !paused) {
            return;
        }
        paused = false;
        try {
            startApp();
        } catch (Throwable ignored) {
        }
    }

    public final String getAppProperty(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        return System.getProperty(key);
    }

    public final boolean isDestroyed() {
        return destroyed;
    }
}
