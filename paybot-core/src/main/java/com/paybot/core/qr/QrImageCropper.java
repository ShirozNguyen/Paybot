package com.paybot.core.qr;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Automatically trims excessive white margins from any QR image and scales it crisply onto a
 * 128x128 Minecraft map canvas with a compact, balanced quiet zone.
 */
public final class QrImageCropper {

    private static final int CANVAS_SIZE = 128;
    private static final int TARGET_PADDING = 4;
    private static final int WHITE_THRESHOLD = 242;

    private QrImageCropper() {}

    /**
     * Crops excess white borders around the QR/logo content and fits it centered into 128x128 RGB.
     */
    public static BufferedImage cropAndFitTo128(BufferedImage src) {
        if (src == null) {
            return null;
        }
        BufferedImage cropped = cropWhiteBorder(src);
        boolean hasColor = detectNonMonochrome(cropped);

        BufferedImage canvas = new BufferedImage(CANVAS_SIZE, CANVAS_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = canvas.createGraphics();
        g2d.setColor(Color.WHITE);
        g2d.fillRect(0, 0, CANVAS_SIZE, CANVAS_SIZE);

        g2d.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                hasColor ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
        );
        g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        int usable = CANVAS_SIZE - (TARGET_PADDING * 2);
        int cw = cropped.getWidth();
        int ch = cropped.getHeight();
        double scale = Math.min((double) usable / cw, (double) usable / ch);
        int drawW = Math.max(1, (int) Math.round(cw * scale));
        int drawH = Math.max(1, (int) Math.round(ch * scale));
        int xOff = (CANVAS_SIZE - drawW) / 2;
        int yOff = (CANVAS_SIZE - drawH) / 2;

        g2d.drawImage(cropped, xOff, yOff, drawW, drawH, null);
        g2d.dispose();
        return canvas;
    }

    /**
     * Trims uniform white borders while keeping the full content bounding box intact.
     */
    public static BufferedImage cropWhiteBorder(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 4 || h <= 4) {
            return src;
        }

        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = src.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (r < WHITE_THRESHOLD || g < WHITE_THRESHOLD || b < WHITE_THRESHOLD) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return src;
        }
        int cropW = maxX - minX + 1;
        int cropH = maxY - minY + 1;
        if (cropW >= w - 2 && cropH >= h - 2) {
            return src;
        }
        return src.getSubimage(minX, minY, cropW, cropH);
    }

    private static boolean detectNonMonochrome(BufferedImage img) {
        int step = Math.max(1, Math.min(img.getWidth(), img.getHeight()) / 64);
        for (int y = 0; y < img.getHeight(); y += step) {
            for (int x = 0; x < img.getWidth(); x += step) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (Math.abs(r - g) > 25 || Math.abs(g - b) > 25 || Math.abs(r - b) > 25) {
                    return true;
                }
            }
        }
        return false;
    }
}
