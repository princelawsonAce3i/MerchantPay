package com.ace3i.merchantpay.psp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HmacSignerTest {

    private static final String SECRET = "test-secret-0123456789abcdef-0123456789";
    private static final String BODY = "{\"eventId\":\"evt_1\",\"amount\":7500}";

    @Test
    void signatureValideAcceptee() {
        String sig = HmacSigner.sign(SECRET, 1_700_000_000L, BODY);
        assertThat(sig).hasSize(64).matches("[0-9a-f]+");
        assertThat(HmacSigner.verify(SECRET, 1_700_000_000L, BODY, sig)).isTrue();
    }

    @Test
    void corpsModifieRejete() {
        String sig = HmacSigner.sign(SECRET, 1_700_000_000L, BODY);
        assertThat(HmacSigner.verify(SECRET, 1_700_000_000L, BODY.replace("7500", "750000"), sig)).isFalse();
    }

    @Test
    void horodatageModifieRejete() {
        String sig = HmacSigner.sign(SECRET, 1_700_000_000L, BODY);
        assertThat(HmacSigner.verify(SECRET, 1_700_000_001L, BODY, sig)).isFalse();
    }

    @Test
    void mauvaiseCleRejetee() {
        String sig = HmacSigner.sign("autre-cle-0123456789abcdef-0123456789", 1_700_000_000L, BODY);
        assertThat(HmacSigner.verify(SECRET, 1_700_000_000L, BODY, sig)).isFalse();
    }

    @Test
    void signatureAbsenteRejetee() {
        assertThat(HmacSigner.verify(SECRET, 1_700_000_000L, BODY, null)).isFalse();
    }
}
