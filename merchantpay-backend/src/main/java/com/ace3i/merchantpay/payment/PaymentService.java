package com.ace3i.merchantpay.payment;

import java.text.NumberFormat;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.ace3i.merchantpay.audit.AuditService;
import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.common.ApiException;
import com.ace3i.merchantpay.common.References;
import com.ace3i.merchantpay.config.MerchantPayProperties;
import com.ace3i.merchantpay.merchant.Merchant;
import com.ace3i.merchantpay.merchant.MerchantService;
import com.ace3i.merchantpay.notification.NotificationController.NotificationService;
import com.ace3i.merchantpay.payment.PaymentDtos.CreatePaymentRequest;
import com.ace3i.merchantpay.payment.PaymentDtos.PaymentRequestResponse;
import com.ace3i.merchantpay.payment.PaymentDtos.PublicPaymentView;
import com.ace3i.merchantpay.payment.PaymentDtos.ReceiptResponse;
import com.ace3i.merchantpay.payment.PaymentDtos.TransactionResponse;
import com.ace3i.merchantpay.payment.PaymentDtos.WebhookAck;
import com.ace3i.merchantpay.payment.PaymentRequest.PaymentRequestRepository;
import com.ace3i.merchantpay.payment.PaymentRequest.Status;
import com.ace3i.merchantpay.payment.PaymentTransaction.PaymentTransactionRepository;
import com.ace3i.merchantpay.payment.WebhookEvent.WebhookEventRepository;
import com.ace3i.merchantpay.psp.PaymentProvider;
import com.ace3i.merchantpay.psp.PaymentProvider.PaymentProviderRepository;
import com.ace3i.merchantpay.psp.PspGateway;
import com.ace3i.merchantpay.psp.PspGateway.InvalidNotificationException;
import com.ace3i.merchantpay.psp.PspGateway.PspInitRequest;
import com.ace3i.merchantpay.psp.PspGateway.PspInitiation;
import com.ace3i.merchantpay.psp.PspGateway.PspNotification;
import com.ace3i.merchantpay.psp.PspGateway.PspPaymentStatus;
import com.ace3i.merchantpay.psp.PspGateway.PspStatusResult;
import com.ace3i.merchantpay.psp.PspGateway.PspUnavailableException;
import com.ace3i.merchantpay.qrcode.MerchantQrCode;
import com.ace3i.merchantpay.qrcode.MerchantQrCode.MerchantQrCodeRepository;
import com.ace3i.merchantpay.qrcode.QrCodeService;

/**
 * Cœur du module paiement. Principes :
 * <ol>
 * <li>les appels au PSP se font hors transaction base de données ;</li>
 * <li>une demande n'est SUCCEEDED qu'après confirmation du statut par l'API du PSP (RG-05) ;</li>
 * <li>les notifications sont authentifiées et idempotentes (RG-06, RG-07) ;</li>
 * <li>les statuts finaux sont immuables (RG-04).</li>
 * </ol>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final int QR_SIZE = 320;

    /** Résultat d'une réconciliation avec le PSP. */
    record ReconcileResult(PspPaymentStatus pspStatus, boolean anomaly) {
        static final ReconcileResult NONE = new ReconcileResult(null, false);
    }

    private final PaymentRequestRepository requests;
    private final PaymentTransactionRepository transactions;
    private final WebhookEventRepository webhookEvents;
    private final MerchantQrCodeRepository qrCodes;
    private final PaymentProviderRepository providers;
    private final MerchantService merchants;
    private final PspGateway psp;
    private final QrCodeService qr;
    private final NotificationService notifications;
    private final AuditService audit;
    private final MerchantPayProperties props;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRequestRepository requests, PaymentTransactionRepository transactions,
            WebhookEventRepository webhookEvents, MerchantQrCodeRepository qrCodes,
            PaymentProviderRepository providers, MerchantService merchants, PspGateway psp, QrCodeService qr,
            NotificationService notifications, AuditService audit, MerchantPayProperties props,
            PlatformTransactionManager txManager) {
        this.requests = requests;
        this.transactions = transactions;
        this.webhookEvents = webhookEvents;
        this.qrCodes = qrCodes;
        this.providers = providers;
        this.merchants = merchants;
        this.psp = psp;
        this.qr = qr;
        this.notifications = notifications;
        this.audit = audit;
        this.props = props;
        this.tx = new TransactionTemplate(txManager);
    }

    // ================================================================== Création (BF-04, BF-05, BF-07)

    public PaymentRequestResponse create(Actor actor, CreatePaymentRequest req, String idempotencyKey) {
        UUID merchantId = actor.requireMerchant();
        String key = normalizeKey(idempotencyKey);

        if (key != null) { // RG-08
            Optional<PaymentRequest> existing = requests.findByMerchantIdAndIdempotencyKey(merchantId, key);
            if (existing.isPresent()) {
                return replayIdempotent(existing.get(), req);
            }
        }

        Merchant merchant = merchants.get(merchantId);
        if (!merchant.isActive()) { // RG-02
            throw ApiException.forbidden("MERCHANT_NOT_ACTIVE",
                    "Votre compte marchand est suspendu : encaissement impossible.");
        }
        if (req.amount() > props.payment().maxAmount()) { // RG-01
            throw ApiException.badRequest("AMOUNT_TOO_HIGH",
                    "Montant maximum autorisé : " + fcfa(props.payment().maxAmount()) + ".");
        }
        long ttl = req.expiresInSeconds() != null ? req.expiresInSeconds() : props.payment().defaultTtlSeconds();
        Instant expiresAt = Instant.now().plusSeconds(ttl);
        PaymentProvider provider = provider();

        PaymentRequest created;
        try {
            created = tx.execute(s -> requests.saveAndFlush(new PaymentRequest(References.dated("MP"), merchantId,
                    provider.getId(), req.amount(), blankToNull(req.description()), key, expiresAt, actor.userId())));
        } catch (DataIntegrityViolationException race) { // même clé envoyée en parallèle
            if (key == null) {
                throw race;
            }
            return replayIdempotent(requests.findByMerchantIdAndIdempotencyKey(merchantId, key).orElseThrow(), req);
        }
        UUID id = created.getId();

        // Appel PSP hors transaction : la base n'est pas verrouillée pendant la latence réseau.
        try {
            PspInitiation init = psp.initiate(new PspInitRequest(created.getReference(), created.getAmount(), "XOF",
                    merchant.getBusinessName(), created.getDescription(), expiresAt));
            tx.executeWithoutResult(s -> {
                PaymentRequest pr = requests.findById(id).orElseThrow();
                pr.markPending(init.pspReference(), init.paymentUrl());
                qrCodes.save(MerchantQrCode.dynamic(merchantId, pr.getId(), qrPayload(pr), pr.getAmount(),
                        pr.getExpiresAt()));
            });
            audit.record(actor.userId(), actor.email(), "PAYMENT_REQUEST_CREATED", "payment_request", id.toString(),
                    created.getReference() + " - " + fcfa(created.getAmount()) + " - PSP " + init.pspReference());
        } catch (PspUnavailableException e) {
            tx.executeWithoutResult(s -> requests.findById(id).orElseThrow()
                    .markFailed("PSP indisponible : réessayez dans quelques instants."));
            audit.record(actor.userId(), actor.email(), "PAYMENT_INIT_FAILED", "payment_request", id.toString(),
                    e.getMessage());
        }
        return toResponse(requests.findById(id).orElseThrow(), true);
    }

    private PaymentRequestResponse replayIdempotent(PaymentRequest existing, CreatePaymentRequest req) {
        if (existing.getAmount() != req.amount()) {
            throw ApiException.conflict("IDEMPOTENCY_MISMATCH",
                    "Cette clé d'idempotence a déjà servi pour un autre montant.");
        }
        return toResponse(existing, existing.getStatus() == Status.PENDING);
    }

    // ================================================================== Consultation

    public PaymentRequestResponse get(Actor actor, UUID id, boolean withQr) {
        PaymentRequest pr = owned(actor, id);
        if (!pr.getStatus().isFinal()) {
            reconcile(id); // filet de sécurité si la notification est perdue (RG-12)
            pr = requests.findById(id).orElseThrow();
        }
        return toResponse(pr, withQr && pr.getStatus() == Status.PENDING);
    }

    public List<PaymentRequestResponse> list(Actor actor, Status status, int limit) {
        UUID m = actor.requireMerchant();
        PageRequest page = PageRequest.of(0, clamp(limit));
        List<PaymentRequest> items = status == null
                ? requests.findByMerchantIdOrderByCreatedAtDesc(m, page)
                : requests.findByMerchantIdAndStatusOrderByCreatedAtDesc(m, status, page);
        return items.stream().map(pr -> toResponse(pr, false)).toList();
    }

    public List<TransactionResponse> transactions(Actor actor, int limit) {
        return transactions.findByMerchantIdOrderByConfirmedAtDesc(actor.requireMerchant(), PageRequest.of(0, clamp(limit)))
                .stream().map(TransactionResponse::of).toList();
    }

    public byte[] qrPng(Actor actor, UUID id) {
        PaymentRequest pr = owned(actor, id);
        return qr.png(qrPayload(pr), QR_SIZE);
    }

    public ReceiptResponse receipt(Actor actor, UUID id) {
        PaymentRequest pr = owned(actor, id);
        if (pr.getStatus() != Status.SUCCEEDED) { // RG-10
            throw ApiException.conflict("RECEIPT_UNAVAILABLE", "Le reçu n'est disponible que pour un paiement confirmé.");
        }
        PaymentTransaction t = transactions.findByPaymentRequestId(id).orElseThrow();
        Merchant m = merchants.get(pr.getMerchantId());
        return new ReceiptResponse(t.getReference(), pr.getReference(), m.getBusinessName(), m.getMerchantCode(),
                m.getPhone(), m.getCity(), t.getAmount(), t.getFeeAmount(), t.getCurrency(), pr.getDescription(),
                t.getConfirmedAt(), provider().getName(), t.getPspTransactionId(), t.getPayerAliasMasked(), "PAYÉ");
    }

    public PaymentRequestResponse cancel(Actor actor, UUID id) {
        PaymentRequest pr = owned(actor, id);
        if (pr.getStatus().isFinal()) {
            throw ApiException.conflict("INVALID_STATE", "Cette demande est déjà clôturée (" + pr.getStatus() + ").");
        }
        if (pr.getPspReference() != null) {
            psp.cancel(pr.getPspReference());
            PspStatusResult s = psp.getStatus(pr.getPspReference());
            if (s.status() == PspPaymentStatus.SUCCEEDED) { // le client a payé juste avant l'annulation
                reconcile(id);
                throw ApiException.conflict("ALREADY_PAID", "Le client a déjà payé : annulation impossible.");
            }
        }
        tx.executeWithoutResult(s -> requests.findById(id).orElseThrow().markCancelled());
        audit.record(actor.userId(), actor.email(), "PAYMENT_REQUEST_CANCELLED", "payment_request", id.toString(),
                pr.getReference());
        return toResponse(requests.findById(id).orElseThrow(), false);
    }

    /** Vue publique après scan du QR (BF-06). */
    public PublicPaymentView publicView(String reference) {
        PaymentRequest pr = requests.findByReference(reference)
                .orElseThrow(() -> ApiException.notFound("QR Code inconnu ou invalide."));
        if (pr.isOverdue(Instant.now())) {
            reconcile(pr.getId());
            pr = requests.findById(pr.getId()).orElseThrow();
        }
        Merchant m = merchants.get(pr.getMerchantId());
        boolean payable = pr.getStatus() == Status.PENDING;
        return new PublicPaymentView(pr.getReference(), m.getBusinessName(), m.getMerchantCode(), m.getCategory(),
                m.getCity(), pr.getAmount(), pr.getCurrency(), pr.getDescription(), pr.getStatus(), pr.getExpiresAt(),
                payable ? pr.getPspReference() : null, payable ? pr.getPspPaymentUrl() : null);
    }

    // ================================================================== Notifications PSP (BF-08)

    public WebhookAck handleNotification(HttpHeaders headers, String rawBody) {
        PspNotification n;
        try {
            n = psp.verifyAndParse(headers, rawBody);
        } catch (InvalidNotificationException e) { // RG-07
            audit.record(null, "PSP", "WEBHOOK_REJECTED", "webhook", null, e.getMessage());
            throw ApiException.unauthorized("INVALID_NOTIFICATION", "Notification rejetée.");
        }

        UUID providerId = provider().getId();
        if (webhookEvents.existsByProviderIdAndEventId(providerId, n.eventId())) { // RG-06
            audit.record(null, "PSP", "WEBHOOK_DUPLICATE", "webhook", n.eventId(), "Notification déjà traitée, ignorée");
            return new WebhookAck("DUPLICATE");
        }
        WebhookEvent event;
        try {
            event = tx.execute(s -> webhookEvents.saveAndFlush(
                    new WebhookEvent(providerId, n.eventId(), n.pspReference(), rawBody)));
        } catch (DataIntegrityViolationException race) {
            return new WebhookAck("DUPLICATE");
        }

        Optional<PaymentRequest> target = requests.findByPspReference(n.pspReference());
        WebhookEvent.Processing processing;
        String detail;
        if (target.isEmpty()) {
            processing = WebhookEvent.Processing.IGNORED;
            detail = "Référence PSP inconnue";
        } else {
            // La notification ne fait jamais foi seule : on interroge le PSP (RG-05).
            ReconcileResult r = reconcile(target.get().getId());
            PaymentRequest after = requests.findById(target.get().getId()).orElseThrow();
            processing = r.anomaly() ? WebhookEvent.Processing.ANOMALY : WebhookEvent.Processing.PROCESSED;
            detail = "Notifié " + n.status() + " ; statut confirmé par le PSP : " + r.pspStatus()
                    + " ; demande " + after.getStatus();
        }
        UUID eventId = event.getId();
        tx.executeWithoutResult(s -> webhookEvents.findById(eventId).orElseThrow().result(processing, detail));
        audit.record(null, "PSP", "WEBHOOK_" + processing, "webhook", n.eventId(), detail);
        return new WebhookAck(processing.name());
    }

    // ================================================================== Expiration (RG-03)

    @Scheduled(fixedDelayString = "${merchantpay.payment.expiration-job-interval-ms}", initialDelay = 15000)
    public void expireOverdue() {
        for (PaymentRequest pr : requests.findByStatusInAndExpiresAtBefore(List.of(Status.CREATED, Status.PENDING),
                Instant.now())) {
            try {
                reconcile(pr.getId());
            } catch (RuntimeException e) {
                log.warn("Expiration de {} impossible : {}", pr.getReference(), e.getMessage());
            }
        }
    }

    // ================================================================== Réconciliation

    /** Aligne la demande sur le statut confirmé par le PSP. Idempotent et tolérant à la concurrence. */
    ReconcileResult reconcile(UUID id) {
        PaymentRequest pr = requests.findById(id).orElseThrow();
        if (pr.getStatus().isFinal()) {
            return ReconcileResult.NONE;
        }
        Instant now = Instant.now();
        if (pr.getPspReference() == null) { // jamais initialisée auprès du PSP
            if (pr.isOverdue(now)) {
                safelyRun(() -> tx.executeWithoutResult(s -> requests.findById(id).orElseThrow().markExpired()));
            }
            return ReconcileResult.NONE;
        }
        PspStatusResult status;
        try {
            status = psp.getStatus(pr.getPspReference());
        } catch (PspUnavailableException | NoSuchElementException e) {
            if (pr.isOverdue(now)) {
                safelyRun(() -> tx.executeWithoutResult(s -> expire(requests.findById(id).orElseThrow(), "PSP injoignable")));
            }
            return ReconcileResult.NONE;
        }
        if (status.status() == PspPaymentStatus.PENDING && pr.isOverdue(now)) {
            psp.cancel(pr.getPspReference());
            safelyRun(() -> tx.executeWithoutResult(s -> expire(requests.findById(id).orElseThrow(), "délai dépassé")));
            return new ReconcileResult(PspPaymentStatus.EXPIRED, false);
        }
        Boolean anomaly = safely(() -> tx.execute(s -> apply(requests.findById(id).orElseThrow(), status)));
        return new ReconcileResult(status.status(), Boolean.TRUE.equals(anomaly));
    }

    /** @return true si une anomalie a été détectée. */
    private boolean apply(PaymentRequest pr, PspStatusResult s) {
        if (pr.getStatus().isFinal()) {
            return false;
        }
        switch (s.status()) {
            case SUCCEEDED -> {
                if (s.amount() != pr.getAmount()) { // RG-09
                    pr.markFailed("ANOMALIE : montant confirmé " + fcfa(s.amount()) + " différent du montant demandé");
                    notifications.notify(pr.getMerchantId(), "PAYMENT_ANOMALY", "Paiement en anomalie",
                            "La demande " + pr.getReference() + " présente un écart de montant. Contactez le support.");
                    audit.record(null, "SYSTEM", "PAYMENT_ANOMALY", "payment_request", pr.getId().toString(),
                            "Attendu " + pr.getAmount() + ", confirmé " + s.amount());
                    return true;
                }
                pr.markSucceeded(s.completedAt());
                transactions.save(new PaymentTransaction(References.dated("TX"), pr, s.pspTransactionId(), 0L,
                        s.payerAliasMasked(), pr.getCompletedAt()));
                notifications.notify(pr.getMerchantId(), "PAYMENT_RECEIVED", "Paiement reçu",
                        "Vous avez reçu " + fcfa(pr.getAmount()) + " (réf. " + pr.getReference() + ").");
                audit.record(null, "SYSTEM", "PAYMENT_SUCCEEDED", "payment_request", pr.getId().toString(),
                        pr.getReference() + " confirmé par le PSP (" + s.pspTransactionId() + ")");
            }
            case FAILED -> {
                pr.markFailed(s.failureReason() == null ? "Paiement refusé par le PSP" : s.failureReason());
                notifications.notify(pr.getMerchantId(), "PAYMENT_FAILED", "Paiement échoué",
                        "Le paiement de " + fcfa(pr.getAmount()) + " (réf. " + pr.getReference() + ") n'a pas abouti.");
                audit.record(null, "SYSTEM", "PAYMENT_FAILED", "payment_request", pr.getId().toString(), pr.getFailureReason());
            }
            case EXPIRED -> expire(pr, "expiré côté PSP");
            case CANCELLED -> pr.markCancelled();
            case PENDING -> { /* rien à faire */ }
        }
        return false;
    }

    private void expire(PaymentRequest pr, String why) {
        if (pr.getStatus().isFinal()) {
            return;
        }
        pr.markExpired();
        audit.record(null, "SYSTEM", "PAYMENT_EXPIRED", "payment_request", pr.getId().toString(),
                pr.getReference() + " : " + why);
    }

    /** Une mise à jour concurrente (webhook + consultation) n'est pas une erreur : l'autre fil a déjà traité. */
    private <T> T safely(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ObjectOptimisticLockingFailureException | DataIntegrityViolationException e) {
            log.info("Mise à jour concurrente ignorée : {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private void safelyRun(Runnable action) {
        safely(() -> {
            action.run();
            return null;
        });
    }

    // ================================================================== Utilitaires

    private PaymentRequest owned(Actor actor, UUID id) {
        // 404 (et non 403) pour ne pas révéler l'existence d'une demande d'un autre marchand (CA-08).
        return requests.findByIdAndMerchantId(id, actor.requireMerchant())
                .orElseThrow(() -> ApiException.notFound("Demande de paiement introuvable."));
    }

    private PaymentProvider provider() {
        return providers.findByCode(psp.providerCode()).orElseThrow();
    }

    String qrPayload(PaymentRequest pr) {
        return props.publicBaseUrl() + "/#/pay/" + pr.getReference();
    }

    private PaymentRequestResponse toResponse(PaymentRequest pr, boolean withQr) {
        return new PaymentRequestResponse(pr.getId(), pr.getReference(), pr.getAmount(), pr.getCurrency(),
                pr.getDescription(), pr.getStatus(), pr.getFailureReason(), pr.getPspReference(),
                pr.getPspPaymentUrl(), qrPayload(pr), withQr ? qr.dataUri(qrPayload(pr), QR_SIZE) : null,
                pr.getExpiresAt(), pr.getCompletedAt(), pr.getCreatedAt(), pr.getStatus() == Status.SUCCEEDED);
    }

    private static String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String k = key.trim();
        if (k.length() > 80 || !k.matches("[A-Za-z0-9._:-]+")) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "En-tête Idempotency-Key invalide.");
        }
        return k;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(limit, 200));
    }

    static String fcfa(long amount) {
        return NumberFormat.getIntegerInstance(Locale.FRANCE).format(amount).replace(' ', ' ')
                .replace(' ', ' ') + " FCFA";
    }
}
