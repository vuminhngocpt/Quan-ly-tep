package javax.microedition.midlet;

import javax.microedition.io.ConnectionNotFoundException;

public abstract class MIDlet {
    public interface LifecycleListener {
        void onNotifyDestroyed(MIDlet midlet);
        void onNotifyPaused(MIDlet midlet);
        void onResumeRequest(MIDlet midlet);
    }

    private static volatile LifecycleListener lifecycleListener;

    private final Object lifecycleLock = new Object();
    private volatile boolean destroyed = false;
    private volatile boolean paused = false;

    protected MIDlet() {
    }

    public static void setLifecycleListener(LifecycleListener listener) {
        lifecycleListener = listener;
    }

    protected abstract void startApp() throws MIDletStateChangeException;

    protected void pauseApp() {
    }

    protected abstract void destroyApp(boolean unconditional) throws MIDletStateChangeException;

    public final void notifyDestroyed() {
        boolean changed = false;
        synchronized (lifecycleLock) {
            if (!destroyed) {
                destroyed = true;
                paused = false;
                changed = true;
            }
        }
        LifecycleListener listener = lifecycleListener;
        if (changed && listener != null) {
            listener.onNotifyDestroyed(this);
        }
    }

    public final void notifyPaused() {
        boolean changed = false;
        synchronized (lifecycleLock) {
            if (!destroyed && !paused) {
                paused = true;
                changed = true;
            }
        }
        if (changed) {
            try {
                pauseApp();
            } catch (Throwable ignored) {
            }
            LifecycleListener listener = lifecycleListener;
            if (listener != null) {
                listener.onNotifyPaused(this);
            }
        }
    }

    public final void resumeRequest() {
        boolean shouldResume = false;
        synchronized (lifecycleLock) {
            if (!destroyed && paused) {
                paused = false;
                shouldResume = true;
            }
        }
        if (shouldResume) {
            LifecycleListener listener = lifecycleListener;
            if (listener != null) {
                listener.onResumeRequest(this);
            }
            try {
                startApp();
            } catch (Throwable ignored) {
            }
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

    public final int checkPermission(String permission) {
        // 0 = denied, 1 = allowed (stub for MIDP 2.0 compatibility)
        return 1;
    }

    public final boolean isDestroyed() {
        return destroyed;
    }

    public final boolean isPaused() {
        return paused;
    }

    public boolean platformRequest(String URL) throws ConnectionNotFoundException {
        if (URL == null || URL.trim().isEmpty()) {
            throw new ConnectionNotFoundException("Empty URL");
        }
        return false;
    }
}
