package com.ace3i.merchantpay.qrcode;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Historique des QR Codes émis (statiques ou liés à une demande de paiement). */
@Entity
@Table(name = "merchant_qr_codes")
public class MerchantQrCode {

    public enum Type { STATIC, DYNAMIC }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID merchantId;
    private UUID paymentRequestId;
    @Column(nullable = false)
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Type qrType;
    @Column(nullable = false)
    private String payload;
    private Long amount;
    private Instant expiresAt;
    private boolean active = true;
    @Column(nullable = false)
    private Instant createdAt;

    protected MerchantQrCode() {
    }

    public static MerchantQrCode dynamic(UUID merchantId, UUID paymentRequestId, String payload, long amount,
            Instant expiresAt) {
        MerchantQrCode q = new MerchantQrCode();
        q.merchantId = merchantId;
        q.paymentRequestId = paymentRequestId;
        q.qrType = Type.DYNAMIC;
        q.payload = payload;
        q.amount = amount;
        q.expiresAt = expiresAt;
        q.createdAt = Instant.now();
        return q;
    }

    public UUID getId() { return id; }
    public String getPayload() { return payload; }

    public interface MerchantQrCodeRepository extends JpaRepository<MerchantQrCode, UUID> {
    }
}
