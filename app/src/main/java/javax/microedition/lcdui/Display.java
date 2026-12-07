package javax.microedition.lcdui;

import android.graphics.Bitmap;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import javax.microedition.midlet.MIDlet;

public class Display {
    private static final WeakHashMap<MIDlet, Display> INSTANCES = new WeakHashMap<>();
    private static volatile Display activeDisplay;
    private static volatile Consumer<Bitmap> frameSink;

    private final MIDlet midlet;
    private Displayable current;
    private int screenWidth = 240;
    private int screenHeight = 320;

    private Display(MIDlet midlet) {
        this.midlet = midlet;
    }

    public static synchronized Display getDisplay(MIDlet m) {
        Display existing = INSTANCES.get(m);
        if (existing == null) {
            existing = new Display(m);
            INSTANCES.put(m, existing);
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
        if (width > 0 && height > 0) {
            this.screenWidth = width;
            this.screenHeight = height;
            if (current != null) {
                current.setSize(width, height);
            }
        }
    }

    public void setCurrent(Displayable nextDisplayable) {
        this.current = nextDisplayable;
        activeDisplay = this;
        if (nextDisplayable != null) {
            nextDisplayable.setSize(screenWidth, screenHeight);
            if (nextDisplayable instanceof Canvas) {
                ((Canvas) nextDisplayable).showNotify();
                renderDisplayable((Canvas) nextDisplayable);
            }
        }
    }

    public Displayable getCurrent() {
        return current;
    }

    public void callSerially(Runnable r) {
        if (r == null) return;
        new Thread(() -> {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }).start();
    }

    public void renderDisplayable(Canvas canvas) {
        Consumer<Bitmap> sink = frameSink;
        if (sink == null || canvas == null) return;

        int w = Math.max(240, Math.min(1280, canvas.getWidth() > 0 ? canvas.getWidth() : screenWidth));
        int h = Math.max(320, Math.min(1280, canvas.getHeight() > 0 ? canvas.getHeight() : screenHeight));

        try {
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas androidCanvas = new android.graphics.Canvas(bmp);
            Graphics g = new Graphics(androidCanvas);
            canvas.paint(g);
            sink.accept(bmp);
            if (!bmp.isRecycled()) {
                bmp.recycle();
            }
        } catch (Throwable ignored) {
        }
    }
}
