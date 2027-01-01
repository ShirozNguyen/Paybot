package com.paybot.utils;

import com.paybot.core.qr.QrImageCropper;
import java.awt.image.BufferedImage;

/**
 * Delegates 128x128 QR cropping and scaling to the shared QrImageCropper in paybot-core.
 * Always invoked on an async thread before dispatching to the server main thread.
 */
public final class QRCanvasRenderer {

    private QRCanvasRenderer() {}

    public static BufferedImage renderTo128Canvas(BufferedImage rawImage) {
        return QrImageCropper.cropAndFitTo128(rawImage);
    }
}
