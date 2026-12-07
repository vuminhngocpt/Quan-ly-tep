package com.nokia.mid.ui;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

public class DirectUtils {
    public static DirectGraphics getDirectGraphics(Graphics g) {
        return new DirectGraphics() {
            private int argb = 0xFFFFFFFF;

            @Override
            public void setARGBColor(int argbColor) {
                this.argb = argbColor;
            }

            @Override
            public void drawImage(Image img, int x, int y, int anchor, int manipulation) {
                if (g != null && img != null) {
                    g.drawImage(img, x, y, anchor);
                }
            }

            @Override
            public void fillPolygon(int[] xPoints, int xOffset, int[] yPoints, int yOffset, int nPoints, int argbColor) {
                if (g != null) {
                    g.setColor(argbColor);
                    int px = (xPoints != null && xOffset >= 0 && xOffset < xPoints.length) ? xPoints[xOffset] : 0;
                    int py = (yPoints != null && yOffset >= 0 && yOffset < yPoints.length) ? yPoints[yOffset] : 0;
                    g.fillRect(px, py, 8, 8);
                }
            }

            @Override
            public void drawPolygon(int[] xPoints, int xOffset, int[] yPoints, int yOffset, int nPoints, int argbColor) {
                fillPolygon(xPoints, xOffset, yPoints, yOffset, nPoints, argbColor);
            }

            @Override
            public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3, int argbColor) {
                if (g != null) {
                    g.setColor(argbColor);
                    g.fillTriangle(x1, y1, x2, y2, x3, y3);
                }
            }

            @Override
            public void getPixels(byte[] pixels, byte[] transparencyMask, int offset, int scanlength, int x, int y, int width, int height, int format) {
                // Stub an toàn
            }

            @Override
            public void getPixels(int[] pixels, int offset, int scanlength, int x, int y, int width, int height, int format) {
                if (pixels != null) {
                    for (int i = Math.max(0, offset); i < pixels.length; i++) {
                        pixels[i] = 0x00000000;
                    }
                }
            }
        };
    }

    public static Image createImage(byte[] data, int offset, int length) {
        return Image.createImage(data, offset, length);
    }
}
