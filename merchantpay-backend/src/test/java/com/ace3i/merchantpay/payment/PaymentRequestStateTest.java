package com.ace3i.merchantpay.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.ace3i.merchantpay.common.ApiException;
import com.ace3i.merchantpay.payment.PaymentRequest.Status;

/** Machine à états (RG-04) : un statut final ne change plus. */
class PaymentRequestStateTest {

    private PaymentRequest newRequest() {
        return new PaymentRequest("MP-TEST", UUID.randomUUID(), UUID.randomUUID(), 7500, null, null,
                Instant.now().plusSeconds(600), UUID.randomUUID());
    }

    @Test
    void parcoursNominal() {
        PaymentRequest pr = newRequest();
        assertThat(pr.getStatus()).isEqualTo(Status.CREATED);
        pr.markPending("SIM-1", "http://psp");
        assertThat(pr.getStatus()).isEqualTo(Status.PENDING);
        pr.markSucceeded(null);
        assertThat(pr.getStatus()).isEqualTo(Status.SUCCEEDED);
        assertThat(pr.getCompletedAt()).isNotNull();
    }

    @Test
    void unSuccesNePeutPlusEchouer() {
        PaymentRequest pr = newRequest();
        pr.markPending("SIM-1", "http://psp");
        pr.markSucceeded(null);
        assertThatThrownBy(() -> pr.markFailed("x")).isInstanceOf(ApiException.class);
        assertThatThrownBy(pr::markExpired).isInstanceOf(ApiException.class);
        assertThatThrownBy(pr::markCancelled).isInstanceOf(ApiException.class);
        assertThat(pr.getStatus()).isEqualTo(Status.SUCCEEDED);
    }

    @Test
    void impossibleDeConfirmerSansPassageParLePsp() {
        PaymentRequest pr = newRequest();
        assertThatThrownBy(() -> pr.markSucceeded(null)).isInstanceOf(ApiException.class);
    }

    @Test
    void uneDemandeExpireeNePeutPlusReussir() {
        PaymentRequest pr = newRequest();
        pr.markPending("SIM-1", "http://psp");
        pr.markExpired();
        assertThatThrownBy(() -> pr.markSucceeded(null)).isInstanceOf(ApiException.class);
    }

    @Test
    void detectionDuDepassement() {
        PaymentRequest pr = newRequest();
        assertThat(pr.isOverdue(Instant.now())).isFalse();
        assertThat(pr.isOverdue(Instant.now().plusSeconds(601))).isTrue();
    }
}
