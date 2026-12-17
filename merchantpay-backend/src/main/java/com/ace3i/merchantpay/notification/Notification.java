package com.ace3i.merchantpay.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID merchantId;
    @Column(nullable = false)
    private String type;
    @Column(nullable = false)
    private String title;
    @Column(nullable = false)
    private String message;
    @Column(name = "read_flag", nullable = false)
    private boolean read;
    @Column(nullable = false)
    private Instant createdAt;

    protected Notification() {
    }

    public Notification(UUID merchantId, String type, String title, String message) {
        this.merchantId = merchantId;
        this.type = type;
        this.title = title;
        this.message = message;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getMerchantId() { return merchantId; }
    public String getType() { return type; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public boolean isRead() { return read; }
    public Instant getCreatedAt() { return createdAt; }

    public interface NotificationRepository extends JpaRepository<Notification, UUID> {

        List<Notification> findTop50ByMerchantIdOrderByCreatedAtDesc(UUID merchantId);

        long countByMerchantIdAndReadFalse(UUID merchantId);

        @Modifying
        @Query("update Notification n set n.read = true where n.merchantId = :m and n.read = false")
        int markAllRead(@Param("m") UUID merchantId);
    }
}
