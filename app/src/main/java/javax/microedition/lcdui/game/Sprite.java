package javax.microedition.lcdui.game;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

public class Sprite extends Layer {
    public static final int TRANS_NONE = Graphics.TRANS_NONE;
    public static final int TRANS_ROT90 = Graphics.TRANS_ROT90;
    public static final int TRANS_ROT180 = Graphics.TRANS_ROT180;
    public static final int TRANS_ROT270 = Graphics.TRANS_ROT270;
    public static final int TRANS_MIRROR = Graphics.TRANS_MIRROR;
    public static final int TRANS_MIRROR_ROT90 = Graphics.TRANS_MIRROR_ROT90;
    public static final int TRANS_MIRROR_ROT180 = Graphics.TRANS_MIRROR_ROT180;
    public static final int TRANS_MIRROR_ROT270 = Graphics.TRANS_MIRROR_ROT270;

    private Image image;
    private final int frameWidth;
    private final int frameHeight;
    private int frameCount = 1;
    private int currentFrame = 0;
    private int[] frameSequence;
    private int transform = TRANS_NONE;
    private int refX = 0;
    private int refY = 0;
    private int colX = 0;
    private int colY = 0;
    private int colWidth;
    private int colHeight;

    public Sprite(Image image) {
        this(image, image != null ? image.getWidth() : 0, image != null ? image.getHeight() : 0);
    }

    public Sprite(Image image, int frameWidth, int frameHeight) {
        super(frameWidth, frameHeight);
        if (image == null || frameWidth <= 0 || frameHeight <= 0) {
            throw new IllegalArgumentException("Invalid Sprite image or frame dimensions");
        }
        this.image = image;
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
        this.colWidth = frameWidth;
        this.colHeight = frameHeight;
        int cols = Math.max(1, image.getWidth() / frameWidth);
        int rows = Math.max(1, image.getHeight() / frameHeight);
        this.frameCount = Math.max(1, cols * rows);
    }

    public Sprite(Sprite s) {
        super(s != null ? s.getWidth() : 0, s != null ? s.getHeight() : 0);
        if (s == null) {
            throw new IllegalArgumentException("Source Sprite is null");
        }
        this.image = s.image;
        this.frameWidth = s.frameWidth;
        this.frameHeight = s.frameHeight;
        this.frameCount = s.frameCount;
        this.currentFrame = s.currentFrame;
        this.frameSequence = s.frameSequence != null ? s.frameSequence.clone() : null;
        this.transform = s.transform;
        this.refX = s.refX;
        this.refY = s.refY;
        this.colX = s.colX;
        this.colY = s.colY;
        this.colWidth = s.colWidth;
        this.colHeight = s.colHeight;
        setPosition(s.getX(), s.getY());
        setVisible(s.isVisible());
    }

    public void defineReferencePixel(int x, int y) {
        this.refX = x;
        this.refY = y;
    }

    public void setRefPixelPosition(int x, int y) {
        setPosition(x - refX, y - refY);
    }

    public int getRefPixelX() {
        return getX() + refX;
    }

    public int getRefPixelY() {
        return getY() + refY;
    }

    public void setFrame(int sequenceIndex) {
        int maxLen = frameSequence != null ? frameSequence.length : frameCount;
        if (sequenceIndex < 0 || sequenceIndex >= maxLen) {
            throw new IndexOutOfBoundsException("Invalid frame index: " + sequenceIndex);
        }
        this.currentFrame = sequenceIndex;
    }

    public int getFrame() {
        return currentFrame;
    }

    public int getRawFrameCount() {
        return frameCount;
    }

    public int getFrameSequenceLength() {
        return frameSequence != null ? frameSequence.length : frameCount;
    }

    public void nextFrame() {
        int len = getFrameSequenceLength();
        if (len > 0) {
            currentFrame = (currentFrame + 1) % len;
        }
    }

    public void prevFrame() {
        int len = getFrameSequenceLength();
        if (len > 0) {
            currentFrame = (currentFrame - 1 + len) % len;
        }
    }

    public void setFrameSequence(int[] sequence) {
        if (sequence == null) {
            this.frameSequence = null;
            this.currentFrame = 0;
            return;
        }
        if (sequence.length < 1) {
            throw new IllegalArgumentException("Frame sequence must not be empty");
        }
        for (int idx : sequence) {
            if (idx < 0 || idx >= frameCount) {
                throw new IndexOutOfBoundsException("Frame index out of bounds: " + idx);
            }
        }
        this.frameSequence = sequence.clone();
        this.currentFrame = 0;
    }

    public void setImage(Image img, int frameWidth, int frameHeight) {
        if (img == null || frameWidth <= 0 || frameHeight <= 0) {
            throw new IllegalArgumentException("Invalid image or frame size");
        }
        this.image = img;
        setSize(frameWidth, frameHeight);
        int cols = Math.max(1, img.getWidth() / frameWidth);
        int rows = Math.max(1, img.getHeight() / frameHeight);
        this.frameCount = Math.max(1, cols * rows);
        this.frameSequence = null;
        this.currentFrame = 0;
    }

    public void defineCollisionRectangle(int x, int y, int width, int height) {
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Negative collision rectangle");
        }
        this.colX = x;
        this.colY = y;
        this.colWidth = width;
        this.colHeight = height;
    }

    public void setTransform(int transform) {
        this.transform = transform;
    }

    public int getTransform() {
        return transform;
    }

    public boolean collidesWith(Sprite other, boolean pixelLevel) {
        if (other == null || !isVisible() || !other.isVisible()) return false;
        int ax1 = getX() + colX;
        int ay1 = getY() + colY;
        int ax2 = ax1 + colWidth;
        int ay2 = ay1 + colHeight;

        int bx1 = other.getX() + other.colX;
        int by1 = other.getY() + other.colY;
        int bx2 = bx1 + other.colWidth;
        int by2 = by1 + other.colHeight;

        return ax1 < bx2 && ax2 > bx1 && ay1 < by2 && ay2 > by1;
    }

    @Override
    public void paint(Graphics g) {
        if (!isVisible() || g == null || image == null) return;
        int rawFrame = frameSequence != null ? frameSequence[currentFrame] : currentFrame;
        int cols = Math.max(1, image.getWidth() / frameWidth);
        int sx = (rawFrame % cols) * frameWidth;
        int sy = (rawFrame / cols) * frameHeight;
        g.drawRegion(image, sx, sy, frameWidth, frameHeight, transform, getX(), getY(), Graphics.TOP | Graphics.LEFT);
    }
}
