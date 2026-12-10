package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.microedition.midlet.MIDlet;

public class Display {
    private static final String TAG = "J2meDisplay";
    private static final ConcurrentHashMap<Integer, Display> INSTANCES = new ConcurrentHashMap<>();
    private static final ExecutorService SERIAL_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "J2meSerialCall");
        t.setDaemon(true);
        return t;
    });

    private static volatile Display activeDisplay;
    private static volatile Consumer<Bitmap> frameSink;

    private final MIDlet midlet;
    private final Object displayLock = new Object();
    private Displayable current;
    private int screenWidth = 240;
    private int screenHeight = 320;
    private int selectedFormIndex = 0;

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

    public boolean flashBacklight(int duration) {
        return false;
    }

    public boolean vibrate(int duration) {
        return false;
    }

    public void configureScreenSize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        Displayable targetToRender;
        synchronized (displayLock) {
            boolean sizeChanged = (this.screenWidth != width || this.screenHeight != height);
            this.screenWidth = width;
            this.screenHeight = height;
            targetToRender = this.current;
            if (targetToRender != null && sizeChanged) {
                targetToRender.setSize(width, height);
                if (targetToRender instanceof Canvas) {
                    ((Canvas) targetToRender).setScreenSize(width, height);
                }
            } else {
                targetToRender = null;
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
            this.selectedFormIndex = 0;
            activeDisplay = this;
            w = this.screenWidth;
            h = this.screenHeight;
        }

        if (previous != null && previous != nextDisplayable && previous instanceof Canvas) {
            try {
                ((Canvas) previous).notifyHidden();
            } catch (Throwable t) {
                Log.w(TAG, "notifyHidden failed", t);
            }
        }

        if (nextDisplayable != null) {
            nextDisplayable.setSize(w, h);
            if (nextDisplayable instanceof Canvas) {
                Canvas canvas = (Canvas) nextDisplayable;
                canvas.setScreenSize(w, h);
                try {
                    canvas.notifyShown();
                } catch (Throwable t) {
                    Log.w(TAG, "notifyShown failed", t);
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

    public boolean handleKeyOnCurrent(int keyCode) {
        Displayable target;
        synchronized (displayLock) {
            target = this.current;
        }
        if (target == null) return false;

        if (target instanceof List) {
            List list = (List) target;
            int size = list.size();
            int currentIdx = list.getSelectedIndex();
            if (keyCode == -1 || keyCode == Canvas.UP) {
                if (size > 0) {
                    int nextIdx = (currentIdx <= 0) ? size - 1 : currentIdx - 1;
                    list.setSelectedIndex(nextIdx, true);
                    renderDisplayable(list);
                }
                return true;
            } else if (keyCode == -2 || keyCode == Canvas.DOWN) {
                if (size > 0) {
                    int nextIdx = (currentIdx < 0 || currentIdx >= size - 1) ? 0 : currentIdx + 1;
                    list.setSelectedIndex(nextIdx, true);
                    renderDisplayable(list);
                }
                return true;
            } else if (keyCode == -5 || keyCode == Canvas.FIRE || keyCode == '\n' || keyCode == '\r') {
                Command selectCmd = list.getSelectCommand() != null ? list.getSelectCommand() : List.SELECT_COMMAND;
                if (selectCmd != null) {
                    invokeCommandListener(target, selectCmd);
                    return true;
                }
            }
        } else if (target instanceof Form) {
            int count = getFormItemCount((Form) target);
            if (keyCode == -1 || keyCode == Canvas.UP) {
                if (count > 0) {
                    synchronized (displayLock) {
                        selectedFormIndex = (selectedFormIndex <= 0) ? count - 1 : selectedFormIndex - 1;
                    }
                    renderDisplayable(target);
                }
                return true;
            } else if (keyCode == -2 || keyCode == Canvas.DOWN) {
                if (count > 0) {
                    synchronized (displayLock) {
                        selectedFormIndex = (selectedFormIndex < 0 || selectedFormIndex >= count - 1)
                                ? 0
                                : selectedFormIndex + 1;
                    }
                    renderDisplayable(target);
                }
                return true;
            } else if (keyCode == -5 || keyCode == Canvas.FIRE || keyCode == '\n' || keyCode == '\r') {
                Command cmd = findSoftKeyCommand(target, true);
                if (cmd != null) {
                    invokeCommandListener(target, cmd);
                    return true;
                }
            }
        }

        if (keyCode == -6 || keyCode == -7) {
            Command cmd = findSoftKeyCommand(target, keyCode == -6);
            if (cmd != null) {
                invokeCommandListener(target, cmd);
                return true;
            }
        }
        return false;
    }

    private int getFormItemCount(Form form) {
        try {
            Method sizeMethod = form.getClass().getMethod("size");
            Object val = sizeMethod.invoke(form);
            if (val instanceof Integer) {
                return Math.max(0, (Integer) val);
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private Command findSoftKeyCommand(Displayable target, boolean leftSoftKey) {
        try {
            Method getCommands = target.getClass().getMethod("getCommands");
            Object result = getCommands.invoke(target);
            if (result instanceof java.util.List) {
                java.util.List<?> cmds = (java.util.List<?>) result;
                for (Object item : cmds) {
                    if (item instanceof Command) {
                        Command c = (Command) item;
                        int type = c.getCommandType();
                        if (leftSoftKey && (type == Command.OK || type == Command.ITEM || type == Command.SCREEN)) {
                            return c;
                        }
                        if (!leftSoftKey && (type == Command.BACK || type == Command.EXIT || type == Command.CANCEL)) {
                            return c;
                        }
                    }
                }
                if (!cmds.isEmpty() && cmds.get(0) instanceof Command) {
                    return (Command) cmds.get(0);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void invokeCommandListener(Displayable target, Command cmd) {
        try {
            Method getListener = target.getClass().getMethod("getCommandListener");
            Object listener = getListener.invoke(target);
            if (listener != null) {
                Method action = listener.getClass().getMethod("commandAction", Command.class, Displayable.class);
                action.setAccessible(true);
                action.invoke(listener, cmd, target);
            }
        } catch (Throwable t) {
            Log.w(TAG, "invokeCommandListener failed", t);
        }
    }

    public void callSerially(Runnable r) {
        if (r == null) return;
        SERIAL_EXECUTOR.execute(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                Log.e(TAG, "callSerially task failed", t);
            }
        });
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

            Paint headerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            headerPaint.setColor(Color.CYAN);
            headerPaint.setTextSize(18f);
            headerPaint.setFakeBoldText(true);

            Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bodyPaint.setColor(Color.WHITE);
            bodyPaint.setTextSize(15f);

            String title = displayable.getTitle();
            String header = (title != null && !title.isEmpty())
                    ? title
                    : displayable.getClass().getSimpleName();
            androidCanvas.drawText(header, 16f, 28f, headerPaint);

            float y = 56f;
            if (displayable instanceof Alert) {
                String text = ((Alert) displayable).getString();
                if (text != null && !text.isEmpty()) {
                    y = drawWrappedText(androidCanvas, text, 16f, y, w - 32f, 20f, bodyPaint);
                }
            } else if (displayable instanceof List) {
                List list = (List) displayable;
                int size = list.size();
                int selectedIdx = list.getSelectedIndex();
                for (int i = 0; i < size && y < h - 24f; i++) {
                    String itemStr = list.getString(i);
                    String prefix = (i == selectedIdx) ? "> " : "  ";
                    bodyPaint.setColor(i == selectedIdx ? Color.YELLOW : Color.WHITE);
                    androidCanvas.drawText(prefix + (itemStr != null ? itemStr : ""), 16f, y, bodyPaint);
                    y += 22f;
                }
            } else if (displayable instanceof TextBox) {
                String text = ((TextBox) displayable).getString();
                if (text != null && !text.isEmpty()) {
                    drawWrappedText(androidCanvas, text, 16f, y, w - 32f, 20f, bodyPaint);
                }
            } else if (displayable instanceof Form) {
                y = renderFormItems((Form) displayable, androidCanvas, y, w - 32f, bodyPaint);
            } else {
                String extraText = invokeOptionalStringGetter(displayable, "getString");
                if (extraText != null && !extraText.isEmpty()) {
                    drawWrappedText(androidCanvas, extraText, 16f, y, w - 32f, 20f, bodyPaint);
                }
            }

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

    private float renderFormItems(
            Form form,
            android.graphics.Canvas canvas,
            float startY,
            float maxWidth,
            Paint paint
    ) {
        float y = startY;
        int activeIdx;
        synchronized (displayLock) {
            activeIdx = selectedFormIndex;
        }
        try {
            Method sizeMethod = form.getClass().getMethod("size");
            Method getMethod = form.getClass().getMethod("get", int.class);
            int count = (Integer) sizeMethod.invoke(form);
            if (count > 0 && (activeIdx < 0 || activeIdx >= count)) {
                activeIdx = 0;
                synchronized (displayLock) {
                    selectedFormIndex = 0;
                }
            }
            for (int i = 0; i < count && y < canvas.getHeight() - 24f; i++) {
                Object item = getMethod.invoke(form, i);
                if (item == null) continue;
                String label = invokeOptionalStringGetter(item, "getLabel");
                String line = (label != null && !label.isEmpty()) ? label : item.getClass().getSimpleName();
                if (item instanceof StringItem) {
                    String txt = ((StringItem) item).getText();
                    if (txt != null && !txt.isEmpty()) {
                        line = line.isEmpty() ? txt : (line + ": " + txt);
                    }
                } else if (item instanceof Gauge) {
                    line += " [" + ((Gauge) item).getValue() + "/" + ((Gauge) item).getMaxValue() + "]";
                } else if (item instanceof ChoiceGroup) {
                    ChoiceGroup cg = (ChoiceGroup) item;
                    int sel = cg.getSelectedIndex();
                    if (sel >= 0 && sel < cg.size()) {
                        line += ": " + cg.getString(sel);
                    }
                } else {
                    String txt = invokeOptionalStringGetter(item, "getText");
                    if (txt != null && !txt.isEmpty()) {
                        line += ": " + txt;
                    }
                }
                boolean isSelected = (i == activeIdx);
                paint.setColor(isSelected ? Color.YELLOW : Color.WHITE);
                String prefix = isSelected ? "> " : "  ";
                y = drawWrappedText(canvas, prefix + line, 16f, y, maxWidth, 20f, paint);
            }
        } catch (Throwable ignored) {
        }
        paint.setColor(Color.WHITE);
        return y;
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

    private static float drawWrappedText(
            android.graphics.Canvas canvas,
            String text,
            float x,
            float startY,
            float maxWidth,
            float lineHeight,
            Paint paint
    ) {
        float y = startY;
        float maxY = canvas.getHeight() - 20f;
        int start = 0;
        int len = text.length();
        while (start < len && y <= maxY) {
            int end = len;
            while (end > start && paint.measureText(text, start, end) > maxWidth) {
                end--;
            }
            if (end == start) {
                end = Math.min(len, start + 1);
            } else if (end < len) {
                int spaceIdx = text.lastIndexOf(' ', end - 1);
                if (spaceIdx > start) {
                    end = spaceIdx + 1;
                }
            }
            canvas.drawText(text, start, end, x, y, paint);
            y += lineHeight;
            start = end;
        }
        return y;
    }

    private static String invokeOptionalStringGetter(Object target, String methodName) {
        try {
            Method m = target.getClass().getMethod(methodName);
            Object val = m.invoke(target);
            return val != null ? val.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
