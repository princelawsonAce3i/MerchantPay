package com.ace3i.merchantpay.psp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signature HMAC-SHA256 du message "timestamp.corps_brut".
 * Utilisée par le PSP simulé ; l'adaptateur PI-SPI appliquera le mécanisme documenté par la BCEAO.
 */
public final class HmacSigner {

    private HmacSigner() {
    }

    public static String sign(String secret, long timestamp, String rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal((timestamp + "." + rawBody).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC indisponible", e);
        }
    }

    /** Comparaison à temps constant pour éviter les attaques temporelles. */
    public static boolean verify(String secret, long timestamp, String rawBody, String signatureHex) {
        if (signatureHex == null) {
            return false;
        }
        byte[] expected = sign(secret, timestamp, rawBody).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = signatureHex.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }
}
