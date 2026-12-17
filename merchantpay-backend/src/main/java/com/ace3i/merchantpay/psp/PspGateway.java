package com.ace3i.merchantpay.psp;

import java.time.Instant;

import org.springframework.http.HttpHeaders;

/**
 * Port d'intégration PSP, exprimé dans le vocabulaire MerchantPay et indépendant du fournisseur.
 * <p>
 * Implémentations :
 * <ul>
 * <li>{@code SimulatedPspGateway} : PSP simulé pour le développement et la démonstration ;</li>
 * <li>adaptateur PI-SPI : à écrire uniquement après lecture de la documentation officielle.</li>
 * </ul>
 */
public interface PspGateway {

    /** Code du fournisseur, aligné sur la table payment_providers. */
    String providerCode();

    /** Initialise un paiement chez le PSP. @throws PspUnavailableException si le PSP ne répond pas. */
    PspInitiation initiate(PspInitRequest request);

    /** Interroge le PSP : seule source de vérité sur le résultat d'un paiement. */
    PspStatusResult getStatus(String pspReference);

    /** Annule un paiement non finalisé (si supporté). */
    void cancel(String pspReference);

    /**
     * Vérifie l'authenticité d'une notification (signature, fraîcheur) puis la décode.
     * @throws InvalidNotificationException si la notification n'est pas authentique.
     */
    PspNotification verifyAndParse(HttpHeaders headers, String rawBody);

    record PspInitRequest(String merchantReference, long amount, String currency, String merchantName,
            String description, Instant expiresAt) {
    }

    record PspInitiation(String pspReference, String paymentUrl) {
    }

    enum PspPaymentStatus { PENDING, SUCCEEDED, FAILED, EXPIRED, CANCELLED }

    record PspStatusResult(String pspReference, PspPaymentStatus status, long amount, String pspTransactionId,
            String payerAliasMasked, Instant completedAt, String failureReason) {
    }

    record PspNotification(String eventId, String pspReference, PspPaymentStatus status, long amount,
            Instant occurredAt) {
    }

    class PspUnavailableException extends RuntimeException {
        public PspUnavailableException(String message) {
            super(message);
        }
    }

    class InvalidNotificationException extends RuntimeException {
        public InvalidNotificationException(String message) {
            super(message);
        }
    }
}
