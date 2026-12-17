package com.ace3i.merchantpay.payment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Notification PSP authentifiée et reçue. L'unicité (provider_id, event_id) garantit l'idempotence.
 */
@Entity
@Table(name = "psp_webhook_events")
public class WebhookEvent {

    public enum Processing { PROCESSED, IGNORED, ANOMALY }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID providerId;
    @Column(nullable = false)
    private String eventId;
    private String pspReference;
    @Column(nullable = false)
    private String payload;
    @Column(nullable = false)
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Processing processingStatus;
    private String detail;
    @Column(nullable = false)
    private Instant receivedAt;

    protected WebhookEvent() {
    }

    public WebhookEvent(UUID providerId, String eventId, String pspReference, String payload) {
        this.providerId = providerId;
        this.eventId = eventId;
        this.pspReference = pspReference;
        this.payload = payload;
        this.processingStatus = Processing.IGNORED;
        this.receivedAt = Instant.now();
    }

    public void result(Processing processing, String detail) {
        this.processingStatus = processing;
        this.detail = detail == null || detail.length() <= 255 ? detail : detail.substring(0, 255);
    }

    public UUID getId() { return id; }
    public String getEventId() { return eventId; }
    public String getPspReference() { return pspReference; }
    public String getPayload() { return payload; }
    public Processing getProcessingStatus() { return processingStatus; }
    public String getDetail() { return detail; }
    public Instant getReceivedAt() { return receivedAt; }

    public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {

        boolean existsByProviderIdAndEventId(UUID providerId, String eventId);

        long countByPspReference(String pspReference);

        List<WebhookEvent> findAllByOrderByReceivedAtDesc(Pageable page);
    }
}
