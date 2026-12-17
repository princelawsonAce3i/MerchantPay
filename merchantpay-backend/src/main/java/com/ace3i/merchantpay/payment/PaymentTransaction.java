package com.ace3i.merchantpay.payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Paiement confirmé par le PSP. Une seule transaction par demande (contrainte d'unicité en base).
 */
@Entity
@Table(name = "transactions")
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, unique = true)
    private String reference;
    @Column(nullable = false, unique = true)
    private UUID paymentRequestId;
    @Column(nullable = false)
    private UUID merchantId;
    @Column(nullable = false)
    private UUID providerId;
    @Column(nullable = false)
    private String pspTransactionId;
    private long amount;
    private long feeAmount;
    private String currency = "XOF";
    private String payerAliasMasked;
    private String status = "CONFIRMED";
    @Column(nullable = false)
    private Instant confirmedAt;
    @Column(nullable = false)
    private Instant createdAt;

    protected PaymentTransaction() {
    }

    public PaymentTransaction(String reference, PaymentRequest pr, String pspTransactionId, long feeAmount,
            String payerAliasMasked, Instant confirmedAt) {
        this.reference = reference;
        this.paymentRequestId = pr.getId();
        this.merchantId = pr.getMerchantId();
        this.providerId = pr.getProviderId();
        this.pspTransactionId = pspTransactionId;
        this.amount = pr.getAmount();
        this.feeAmount = feeAmount;
        this.payerAliasMasked = payerAliasMasked;
        this.confirmedAt = confirmedAt;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getReference() { return reference; }
    public UUID getPaymentRequestId() { return paymentRequestId; }
    public UUID getMerchantId() { return merchantId; }
    public String getPspTransactionId() { return pspTransactionId; }
    public long getAmount() { return amount; }
    public long getFeeAmount() { return feeAmount; }
    public String getCurrency() { return currency; }
    public String getPayerAliasMasked() { return payerAliasMasked; }
    public String getStatus() { return status; }
    public Instant getConfirmedAt() { return confirmedAt; }

    public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {

        Optional<PaymentTransaction> findByPaymentRequestId(UUID paymentRequestId);

        long countByPaymentRequestId(UUID paymentRequestId);

        List<PaymentTransaction> findByMerchantIdOrderByConfirmedAtDesc(UUID merchantId, Pageable page);

        List<PaymentTransaction> findByMerchantIdAndConfirmedAtAfterOrderByConfirmedAtAsc(UUID merchantId,
                Instant after);

        @Query("select coalesce(sum(t.amount), 0) from PaymentTransaction t where t.merchantId = :m")
        long totalAmount(@Param("m") UUID merchantId);

        @Query("select coalesce(sum(t.amount), 0) from PaymentTransaction t where t.merchantId = :m and t.confirmedAt >= :from")
        long totalAmountSince(@Param("m") UUID merchantId, @Param("from") Instant from);

        @Query("select coalesce(sum(t.feeAmount), 0) from PaymentTransaction t where t.merchantId = :m")
        long totalFees(@Param("m") UUID merchantId);

        long countByMerchantId(UUID merchantId);

        @Query("select coalesce(sum(t.amount), 0) from PaymentTransaction t")
        long totalAmountGlobal();
    }
}
