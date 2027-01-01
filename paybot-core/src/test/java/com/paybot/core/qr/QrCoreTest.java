package com.paybot.core.qr;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class QrCoreTest {

    @Test
    void normalizesTemplatesAccurately() {
        assertEquals("qr_only", QrTemplateNormalizer.normalizeVietQrTemplate(null));
        assertEquals("qr_only", QrTemplateNormalizer.normalizeVietQrTemplate("qronly"));
        assertEquals("compact", QrTemplateNormalizer.normalizeVietQrTemplate("COMPACT"));
        assertEquals("compact2", QrTemplateNormalizer.normalizeVietQrTemplate("compact2"));
        assertEquals("print", QrTemplateNormalizer.normalizeVietQrTemplate("print"));
        assertEquals("qronly", QrTemplateNormalizer.toSePayTemplate("qr_only"));
        assertEquals("compact", QrTemplateNormalizer.toSePayTemplate("compact2"));
        assertTrue(QrTemplateNormalizer.isFramedTemplate("compact"));
        assertFalse(QrTemplateNormalizer.isFramedTemplate("qr_only"));
    }

    @Test
    void rasterizesSvgWithTransformsAndCrimsonLogo() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"200\" viewBox=\"0 0 200 200\">"
                + "<rect width=\"200\" height=\"200\" fill=\"#ffffff\"/>"
                + "<g transform=\"translate(20 20) scale(2)\">"
                + "<path fill=\"#111111\" d=\"M0 0h20v20h-20z\"/>"
                + "<path fill=\"#A01E21\" d=\"M30 30h20v20h-20z\"/>"
                + "</g></svg>";
        BufferedImage img = VietQrSvgRasterizer.rasterize(svg, 200);
        assertNotNull(img);
        int darkRgb = img.getRGB(40, 40);
        int redRgb = img.getRGB(100, 100);
        assertTrue(((darkRgb >> 16) & 0xFF) < 40);
        assertTrue(((redRgb >> 16) & 0xFF) > 130 && ((redRgb >> 8) & 0xFF) < 60);
    }

    @Test
    void cropsExcessiveWhiteBorderCleanly() {
        BufferedImage src = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = src.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 300, 300);
        g.setColor(Color.BLACK);
        g.fillRect(100, 100, 100, 100);
        g.dispose();

        BufferedImage cropped = QrImageCropper.cropWhiteBorder(src);
        assertEquals(100, cropped.getWidth());
        assertEquals(100, cropped.getHeight());

        BufferedImage out = QrImageCropper.cropAndFitTo128(src);
        assertEquals(128, out.getWidth());
        assertEquals(128, out.getHeight());
        // Center pixel is black, far corner pixel is white quiet-zone padding
        assertEquals(0, (out.getRGB(64, 64) >> 16) & 0xFF);
        assertEquals(255, (out.getRGB(0, 0) >> 16) & 0xFF);
    }

    @Test
    void matchesColoredMapPaletteIds() {
        byte whiteId = MinecraftMapColorPalette.findClosestMapColor(0xFFFFFF);
        byte blackId = MinecraftMapColorPalette.findClosestMapColor(0x000000);
        byte redId = MinecraftMapColorPalette.findClosestMapColor(0xA01E21);
        assertNotEquals(whiteId, blackId);
        assertNotEquals(whiteId, redId);
        assertNotEquals(blackId, redId);
    }

    @Test
    void buildsQuickLinkWithConfiguredTemplate() {
        String url = VietQrMultiProviderClient.buildVietQrQuickLink(
                "970422", "0123456789", "NGUYEN VAN A", 50000, "NT123", "compact");
        assertTrue(url.startsWith("https://img.vietqr.io/image/970422-0123456789-compact.png?"));
        assertTrue(url.contains("amount=50000"));
        assertTrue(url.contains("addInfo=NT123"));
        assertTrue(url.contains("accountName=NGUYEN+VAN+A"));
    }
}
