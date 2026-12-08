package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.microedition.midlet.MIDlet;

public class Display {
    private static final String TAG = "J2meDisplay";
    private static final ConcurrentHashMap<Integer, Display> INSTANCES = new ConcurrentHashMap<>();
    private static volatile Display activeDisplay;
    private static volatile Consumer<Bitmap> frameSink;

    private final MIDlet midlet;
    private final Object displayLock = new Object();
    private Displayable current;
    private int screenWidth = 240;
    private int screenHeight = 320;

    private Display(MIDlet midlet, int initWidth, int initHeight) {
        this.midlet = midlet;
        if (initWidth > 0) this.screenWidth = initWidth;
        if (initHeight > 0) this.screenHeight = initHeight;
    }

    public static synchronized Display getDisplay(MIDlet m) {
        int baseW = activeDisplay != null ? activeDisplay.screenWidth : 240;
        int baseH = activeDisplay != null ? activeDisplay.screenHeight : 320;

        if (m == null) {
            if (activeDisplay != null) {
                return activeDisplay;
            }
            Display fallback = new Display(null, baseW, baseH);
            activeDisplay = fallback;
            return fallback;
        }

        int key = System.identityHashCode(m);
        Display existing = INSTANCES.get(key);
        if (existing == null) {
            existing = new Display(m, baseW, baseH);
            INSTANCES.put(key, existing);
        }
        activeDisplay = existing;
        return existing;
    }

    public static Display getActiveDisplay() {
        return activeDisplay;
    }

    public static void setFrameSink(Consumer<Bitmap> sink) {
        frameSink = sink;
    }

    public void configureScreenSize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        Displayable targetToRender = null;
        synchronized (displayLock) {
            this.screenWidth = width;
            this.screenHeight = height;
            if (current != null) {
                current.setSize(width, height);
                if (current instanceof Canvas) {
                    ((Canvas) current).setScreenSize(width, height);
                }
                targetToRender = current;
            }
        }
        if (targetToRender != null) {
            renderDisplayable(targetToRender);
        }
    }

    public void setCurrent(Displayable nextDisplayable) {
        Displayable previous;
        int w;
        int h;
        synchronized (displayLock) {
            previous = this.current;
            this.current = nextDisplayable;
            activeDisplay = this;
            w = this.screenWidth;
            h = this.screenHeight;
        }

        if (previous != null && previous != nextDisplayable && previous instanceof Canvas) {
            try {
                ((Canvas) previous).hideNotify();
            } catch (Throwable t) {
                Log.w(TAG, "hideNotify failed", t);
            }
        }

        if (nextDisplayable != null) {
            nextDisplayable.setSize(w, h);
            if (nextDisplayable instanceof Canvas) {
                Canvas canvas = (Canvas) nextDisplayable;
                canvas.setScreenSize(w, h);
                try {
                    canvas.showNotify();
                } catch (Throwable t) {
                    Log.w(TAG, "showNotify failed", t);
                }
                renderDisplayable(canvas);
            } else {
                renderDisplayable(nextDisplayable);
            }
        }
    }

    public void setCurrent(Displayable alert, Displayable nextDisplayable) {
        if (alert != null) {
            setCurrent(alert);
        } else if (nextDisplayable != null) {
            setCurrent(nextDisplayable);
        }
    }

    public Displayable getCurrent() {
        synchronized (displayLock) {
            return current;
        }
    }

    public void callSerially(Runnable r) {
        if (r == null) return;
        new Thread(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                Log.e(TAG, "callSerially task failed", t);
            }
        }, "J2meSerialCall").start();
    }

    public void renderDisplayable(Displayable displayable) {
        if (displayable == null) return;
        if (displayable instanceof Canvas) {
            renderDisplayable((Canvas) displayable);
            return;
        }

        Consumer<Bitmap> sink = frameSink;
        if (sink == null) return;

        int fallbackW;
        int fallbackH;
        synchronized (displayLock) {
            fallbackW = screenWidth;
            fallbackH = screenHeight;
        }

        int w = Math.max(240, Math.min(1280, displayable.getWidth() > 0 ? displayable.getWidth() : fallbackW));
        int h = Math.max(320, Math.min(1280, displayable.getHeight() > 0 ? displayable.getHeight() : fallbackH));

        Bitmap bmp = null;
        try {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas androidCanvas = new android.graphics.Canvas(bmp);
            androidCanvas.drawColor(Color.BLACK);

            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setTextSize(16f);

            String title = displayable.getTitle();
            String label = (title != null && !title.isEmpty())
                    ? title
                    : displayable.getClass().getSimpleName();
            androidCanvas.drawText(label, 16f, 36f, paint);

            sink.accept(bmp);
        } catch (Throwable t) {
            Log.e(TAG, "renderDisplayable(Displayable) failed for " + displayable.getClass().getName(), t);
        } finally {
            if (bmp != null && !bmp.isRecycled()) {
                try {
                    bmp.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public void renderDisplayable(Canvas canvas) {
        Consumer<Bitmap> sink = frameSink;
        if (sink == null || canvas == null) return;

        int fallbackW;
        int fallbackH;
        synchronized (displayLock) {
            fallbackW = screenWidth;
            fallbackH = screenHeight;
        }

        int w = Math.max(240, Math.min(1280, canvas.getWidth() > 0 ? canvas.getWidth() : fallbackW));
        int h = Math.max(320, Math.min(1280, canvas.getHeight() > 0 ? canvas.getHeight() : fallbackH));

        Bitmap bmp = null;
        try {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas androidCanvas = new android.graphics.Canvas(bmp);
            androidCanvas.drawColor(Color.BLACK);

            Graphics g = new Graphics(androidCanvas);
            canvas.invokePaint(g);
            sink.accept(bmp);
        } catch (Throwable t) {
            Log.e(TAG, "renderDisplayable(Canvas) failed for " + canvas.getClass().getName(), t);
        } finally {
            if (bmp != null && !bmp.isRecycled()) {
                try {
                    bmp.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
