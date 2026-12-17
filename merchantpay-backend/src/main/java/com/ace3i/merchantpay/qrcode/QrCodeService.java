package com.ace3i.merchantpay.qrcode;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

/**
 * Génère les images de QR Code côté serveur (aucune dépendance côté client).
 * Le contenu (payload) est un lien MerchantPay ; il sera remplacé par le format QR interopérable
 * officiel dès que sa spécification sera connue.
 */
@Service
public class QrCodeService {

    private static final int DARK = 0xFF0B2545;   // bleu profond de la charte
    private static final int LIGHT = 0xFFFFFFFF;

    public byte[] png(String payload, int size) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                            EncodeHintType.MARGIN, 2,
                            EncodeHintType.CHARACTER_SET, "UTF-8"));
            BufferedImage img = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < matrix.getWidth(); x++) {
                for (int y = 0; y < matrix.getHeight(); y++) {
                    img.setRGB(x, y, matrix.get(x, y) ? DARK : LIGHT);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("Génération du QR Code impossible", e);
        }
    }

    public String dataUri(String payload, int size) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png(payload, size));
    }
}
