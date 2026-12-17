package com.ace3i.merchantpay.payment;

import java.time.Instant;
import java.util.UUID;

import com.ace3i.merchantpay.merchant.MerchantCategory;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    public record CreatePaymentRequest(
            @NotNull @Min(value = 1, message = "le montant doit être positif") Long amount,
            @Size(max = 140) String description,
            @Min(60) @Max(3600) Integer expiresInSeconds) {
    }

    public record PaymentRequestResponse(UUID id, String reference, long amount, String currency, String description,
            PaymentRequest.Status status, String failureReason, String pspReference, String pspPaymentUrl,
            String qrPayload, String qrImage, Instant expiresAt, Instant completedAt, Instant createdAt,
            boolean receiptAvailable) {
    }

    public record TransactionResponse(UUID id, String reference, UUID paymentRequestId, long amount, long feeAmount,
            String currency, String payerAliasMasked, String pspTransactionId, Instant confirmedAt) {

        public static TransactionResponse of(PaymentTransaction t) {
            return new TransactionResponse(t.getId(), t.getReference(), t.getPaymentRequestId(), t.getAmount(),
                    t.getFeeAmount(), t.getCurrency(), t.getPayerAliasMasked(), t.getPspTransactionId(),
                    t.getConfirmedAt());
        }
    }

    public record ReceiptResponse(String receiptNumber, String paymentReference, String merchantName,
            String merchantCode, String merchantPhone, String merchantCity, long amount, long feeAmount,
            String currency, String description, Instant paidAt, String provider, String pspTransactionId,
            String payerAliasMasked, String status) {
    }

    /** Ce que voit le client après le scan : uniquement des informations publiques. */
    public record PublicPaymentView(String reference, String merchantName, String merchantCode,
            MerchantCategory category, String city, long amount, String currency, String description,
            PaymentRequest.Status status, Instant expiresAt, String pspReference, String pspPaymentUrl) {
    }

    public record WebhookAck(String result) {
    }
}
