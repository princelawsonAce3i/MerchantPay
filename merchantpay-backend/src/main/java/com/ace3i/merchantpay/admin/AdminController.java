package com.ace3i.merchantpay.admin;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ace3i.merchantpay.audit.AuditLog;
import com.ace3i.merchantpay.audit.AuditService;
import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.merchant.Merchant;
import com.ace3i.merchantpay.merchant.MerchantDtos.ChangeStatusRequest;
import com.ace3i.merchantpay.merchant.MerchantDtos.MerchantResponse;
import com.ace3i.merchantpay.merchant.MerchantService;
import com.ace3i.merchantpay.payment.PaymentRequest;
import com.ace3i.merchantpay.payment.PaymentRequest.PaymentRequestRepository;
import com.ace3i.merchantpay.payment.PaymentTransaction.PaymentTransactionRepository;
import com.ace3i.merchantpay.payment.WebhookEvent;
import com.ace3i.merchantpay.payment.WebhookEvent.WebhookEventRepository;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Administration")
public class AdminController {

    public record AdminPaymentItem(UUID id, String reference, UUID merchantId, long amount,
            PaymentRequest.Status status, String pspReference, String failureReason, Instant createdAt,
            Instant completedAt) {
    }

    public record WebhookEventItem(UUID id, String eventId, String pspReference, WebhookEvent.Processing processing,
            String detail, Instant receivedAt) {
    }

    public record Overview(long merchants, long activeMerchants, long confirmedTotal,
            Map<PaymentRequest.Status, Long> requestsByStatus) {
    }

    private final MerchantService merchants;
    private final PaymentRequestRepository requests;
    private final PaymentTransactionRepository transactions;
    private final WebhookEventRepository webhookEvents;
    private final AuditService audit;

    public AdminController(MerchantService merchants, PaymentRequestRepository requests,
            PaymentTransactionRepository transactions, WebhookEventRepository webhookEvents, AuditService audit) {
        this.merchants = merchants;
        this.requests = requests;
        this.transactions = transactions;
        this.webhookEvents = webhookEvents;
        this.audit = audit;
    }

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    @Operation(summary = "Vue globale de la plateforme")
    public Overview overview() {
        List<Merchant> all = merchants.all();
        Map<PaymentRequest.Status, Long> byStatus = new EnumMap<>(PaymentRequest.Status.class);
        for (Object[] row : requests.countByStatusGlobal()) {
            byStatus.put((PaymentRequest.Status) row[0], (Long) row[1]);
        }
        return new Overview(all.size(), all.stream().filter(Merchant::isActive).count(),
                transactions.totalAmountGlobal(), byStatus);
    }

    @GetMapping("/merchants")
    @Operation(summary = "Liste des marchands")
    public List<MerchantResponse> merchants() {
        return merchants.all().stream().map(MerchantResponse::of).toList();
    }

    @PostMapping("/merchants/{id}/status")
    @Operation(summary = "Activer ou suspendre un marchand")
    public MerchantResponse changeStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody ChangeStatusRequest req) {
        return MerchantResponse.of(merchants.changeStatus(Actor.from(jwt), id, req));
    }

    @GetMapping("/payment-requests")
    @Transactional(readOnly = true)
    @Operation(summary = "Supervision des demandes de paiement")
    public List<AdminPaymentItem> payments(@RequestParam(defaultValue = "100") int limit) {
        return requests.findAllByOrderByCreatedAtDesc(PageRequest.of(0, Math.min(limit, 500))).stream()
                .map(p -> new AdminPaymentItem(p.getId(), p.getReference(), p.getMerchantId(), p.getAmount(),
                        p.getStatus(), p.getPspReference(), p.getFailureReason(), p.getCreatedAt(), p.getCompletedAt()))
                .toList();
    }

    @GetMapping("/webhook-events")
    @Transactional(readOnly = true)
    @Operation(summary = "Notifications PSP reçues (authentifiées)")
    public List<WebhookEventItem> webhookEvents(@RequestParam(defaultValue = "100") int limit) {
        return webhookEvents.findAllByOrderByReceivedAtDesc(PageRequest.of(0, Math.min(limit, 500))).stream()
                .map(e -> new WebhookEventItem(e.getId(), e.getEventId(), e.getPspReference(),
                        e.getProcessingStatus(), e.getDetail(), e.getReceivedAt()))
                .toList();
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Journal d'audit (opérations sensibles, rejets, incidents)")
    public List<AuditLog> auditLogs(@RequestParam(defaultValue = "200") int limit) {
        return audit.latest(Math.min(limit, 1000));
    }
}
