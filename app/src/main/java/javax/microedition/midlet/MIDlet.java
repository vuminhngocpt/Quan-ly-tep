package javax.microedition.midlet;

public abstract class MIDlet {
    private boolean destroyed = false;

    protected MIDlet() {
    }

    protected abstract void startApp() throws MIDletStateChangeException;

    protected void pauseApp() {
    }

    protected abstract void destroyApp(boolean unconditional) throws MIDletStateChangeException;

    public final void notifyDestroyed() {
        destroyed = true;
    }

    public final void notifyPaused() {
        pauseApp();
    }

    public final String getAppProperty(String key) {
        if (key == null) return null;
        return System.getProperty(key);
    }

    public final boolean isDestroyed() {
        return destroyed;
    }
}
