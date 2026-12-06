package com.evan.batterydirect;

import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;

final class PairQr {
    private PairQr() {}

    static BitMatrix image(String payload, int size) throws WriterException {
        return new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size);
    }

    static String read(byte[] frame, int width, int height) {
        if (frame == null || width <= 0 || height <= 0 || (long) width * height > frame.length)
            return null;
        try {
            LuminanceSource gray = new PlanarYUVLuminanceSource(frame, width, height, 0, 0, width, height, false);
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(gray))).getText();
        } catch (ReaderException noCode) {
            return null;
        }
    }
}
