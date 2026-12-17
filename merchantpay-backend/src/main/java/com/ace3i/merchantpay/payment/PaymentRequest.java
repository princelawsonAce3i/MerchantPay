package com.ace3i.merchantpay.payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ace3i.merchantpay.common.ApiException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Demande de paiement émise par un marchand. Porte la machine à états du paiement.
 */
@Entity
@Table(name = "payment_requests")
public class PaymentRequest {

    public enum Status {
        CREATED, PENDING, SUCCEEDED, FAILED, EXPIRED, CANCELLED;

        public boolean isFinal() {
            return this == SUCCEEDED || this == FAILED || this == EXPIRED || this == CANCELLED;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, unique = true)
    private String reference;
    @Column(nullable = false)
    private UUID merchantId;
    private UUID pointOfSaleId;
    @Column(nullable = false)
    private UUID providerId;
    @Column(nullable = false)
    private long amount;
    @Column(nullable = false)
    private String currency = "XOF";
    private String description;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    private String idempotencyKey;
    private String pspReference;
    private String pspPaymentUrl;
    private String failureReason;
    @Column(nullable = false)
    private Instant expiresAt;
    private Instant completedAt;
    @Column(nullable = false)
    private UUID createdBy;
    @Version
    private long version;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;

    protected PaymentRequest() {
    }

    public PaymentRequest(String reference, UUID merchantId, UUID providerId, long amount, String description,
            String idempotencyKey, Instant expiresAt, UUID createdBy) {
        this.reference = reference;
        this.merchantId = merchantId;
        this.providerId = providerId;
        this.amount = amount;
        this.description = description;
        this.idempotencyKey = idempotencyKey;
        this.expiresAt = expiresAt;
        this.createdBy = createdBy;
        this.status = Status.CREATED;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    // ---------------------------------------------------------------- Transitions autorisées (RG-04)

    public void markPending(String pspReference, String paymentUrl) {
        requireStatus(Status.CREATED);
        this.pspReference = pspReference;
        this.pspPaymentUrl = paymentUrl;
        this.status = Status.PENDING;
    }

    public void markSucceeded(Instant at) {
        requireStatus(Status.PENDING);
        this.status = Status.SUCCEEDED;
        this.completedAt = at == null ? Instant.now() : at;
    }

    public void markFailed(String reason) {
        if (status.isFinal()) {
            throw illegal(Status.FAILED);
        }
        this.status = Status.FAILED;
        this.failureReason = reason;
        this.completedAt = Instant.now();
    }

    public void markExpired() {
        requireStatus(Status.PENDING, Status.CREATED);
        this.status = Status.EXPIRED;
        this.completedAt = Instant.now();
    }

    public void markCancelled() {
        requireStatus(Status.PENDING, Status.CREATED);
        this.status = Status.CANCELLED;
        this.completedAt = Instant.now();
    }

    public boolean isOverdue(Instant now) {
        return !status.isFinal() && now.isAfter(expiresAt);
    }

    private void requireStatus(Status... allowed) {
        for (Status s : allowed) {
            if (status == s) {
                return;
            }
        }
        throw illegal(null);
    }

    private ApiException illegal(Status target) {
        return ApiException.conflict("INVALID_STATE",
                "Opération impossible : la demande est " + status + (target == null ? "" : " (cible " + target + ")"));
    }

    // Package-private pour les tests uniquement
    void forceExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public UUID getId() { return id; }
    public String getReference() { return reference; }
    public UUID getMerchantId() { return merchantId; }
    public UUID getProviderId() { return providerId; }
    public long getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public Status getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPspReference() { return pspReference; }
    public String getPspPaymentUrl() { return pspPaymentUrl; }
    public String getFailureReason() { return failureReason; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getCreatedAt() { return createdAt; }

    public interface PaymentRequestRepository extends JpaRepository<PaymentRequest, UUID> {

        Optional<PaymentRequest> findByIdAndMerchantId(UUID id, UUID merchantId);

        Optional<PaymentRequest> findByMerchantIdAndIdempotencyKey(UUID merchantId, String idempotencyKey);

        Optional<PaymentRequest> findByReference(String reference);

        Optional<PaymentRequest> findByPspReference(String pspReference);

        List<PaymentRequest> findByMerchantIdOrderByCreatedAtDesc(UUID merchantId, Pageable page);

        List<PaymentRequest> findByMerchantIdAndStatusOrderByCreatedAtDesc(UUID merchantId, Status status,
                Pageable page);

        List<PaymentRequest> findAllByOrderByCreatedAtDesc(Pageable page);

        List<PaymentRequest> findByStatusInAndExpiresAtBefore(List<Status> statuses, Instant before);

        @Query("select p.status, count(p) from PaymentRequest p where p.merchantId = :merchantId group by p.status")
        List<Object[]> countByStatus(@Param("merchantId") UUID merchantId);

        @Query("select p.status, count(p) from PaymentRequest p group by p.status")
        List<Object[]> countByStatusGlobal();
    }
}
