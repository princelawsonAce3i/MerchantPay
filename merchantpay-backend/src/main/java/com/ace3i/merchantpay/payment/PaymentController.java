package com.ace3i.merchantpay.payment;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.payment.PaymentDtos.CreatePaymentRequest;
import com.ace3i.merchantpay.payment.PaymentDtos.PaymentRequestResponse;
import com.ace3i.merchantpay.payment.PaymentDtos.PublicPaymentView;
import com.ace3i.merchantpay.payment.PaymentDtos.ReceiptResponse;
import com.ace3i.merchantpay.payment.PaymentDtos.TransactionResponse;
import com.ace3i.merchantpay.payment.PaymentDtos.WebhookAck;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    // ------------------------------------------------------------------ Marchand

    @PostMapping("/payment-requests")
    @Tag(name = "Paiements")
    @Operation(summary = "Créer une demande de paiement et son QR dynamique",
            description = "L'en-tête Idempotency-Key évite les doublons en cas de nouvelle tentative réseau.")
    public ResponseEntity<PaymentRequestResponse> create(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreatePaymentRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(Actor.from(jwt), request, idempotencyKey));
    }

    @GetMapping("/payment-requests")
    @Tag(name = "Paiements")
    @Operation(summary = "Historique des demandes de paiement")
    public List<PaymentRequestResponse> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) PaymentRequest.Status status,
            @RequestParam(defaultValue = "50") int limit) {
        return service.list(Actor.from(jwt), status, limit);
    }

    @GetMapping("/payment-requests/{id}")
    @Tag(name = "Paiements")
    @Operation(summary = "Détail et statut d'une demande (réconciliée avec le PSP si en attente)")
    public PaymentRequestResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean withQr) {
        return service.get(Actor.from(jwt), id, withQr);
    }

    @GetMapping(value = "/payment-requests/{id}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    @Tag(name = "Paiements")
    @Operation(summary = "Image PNG du QR Code")
    public ResponseEntity<byte[]> qr(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.IMAGE_PNG).body(service.qrPng(Actor.from(jwt), id));
    }

    @PostMapping("/payment-requests/{id}/cancel")
    @Tag(name = "Paiements")
    @Operation(summary = "Annuler une demande en attente")
    public PaymentRequestResponse cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.cancel(Actor.from(jwt), id);
    }

    @GetMapping("/payment-requests/{id}/receipt")
    @Tag(name = "Paiements")
    @Operation(summary = "Reçu d'un paiement confirmé")
    public ReceiptResponse receipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.receipt(Actor.from(jwt), id);
    }

    @GetMapping("/transactions")
    @Tag(name = "Paiements")
    @Operation(summary = "Transactions confirmées")
    public List<TransactionResponse> transactions(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "50") int limit) {
        return service.transactions(Actor.from(jwt), limit);
    }

    // ------------------------------------------------------------------ Public

    @GetMapping("/public/pay/{reference}")
    @Tag(name = "Public")
    @Operation(summary = "Vérification client après scan du QR Code")
    public PublicPaymentView publicView(@PathVariable String reference) {
        return service.publicView(reference);
    }

    // ------------------------------------------------------------------ PSP

    @PostMapping(value = "/webhooks/psp", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Tag(name = "Notifications PSP")
    @Operation(summary = "Réception des notifications du PSP (signature HMAC obligatoire)")
    public WebhookAck webhook(@RequestHeader HttpHeaders headers, @RequestBody String rawBody) {
        return service.handleNotification(headers, rawBody);
    }
}
