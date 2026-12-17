package com.ace3i.merchantpay.psp.sim;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.ace3i.merchantpay.common.References;
import com.ace3i.merchantpay.config.MerchantPayProperties;
import com.ace3i.merchantpay.psp.HmacSigner;
import com.ace3i.merchantpay.psp.PspGateway;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.annotation.PreDestroy;

/**
 * PSP SIMULÉ. Reproduit le comportement attendu d'un PSP (initialisation, parcours client, notification
 * signée, consultation de statut) pour développer et démontrer sans dépendre du sandbox réel.
 * Il ne reflète PAS l'API PI-SPI, dont la documentation n'a pas encore pu être consultée.
 */
@Component
@ConditionalOnProperty(name = "merchantpay.psp.provider", havingValue = "SIMULATED", matchIfMissing = true)
public class SimulatedPspGateway implements PspGateway {

    public static final String HEADER_TIMESTAMP = "X-PSP-Timestamp";
    public static final String HEADER_SIGNATURE = "X-PSP-Signature";

    private static final Logger log = LoggerFactory.getLogger(SimulatedPspGateway.class);

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "psp-sim-webhook");
        t.setDaemon(true);
        return t;
    });
    // HttpURLConnection : pas de sélecteur NIO, robuste sur les postes Windows verrouillés.
    private final RestClient http = RestClient.builder()
            .requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory()).build();
    private final MerchantPayProperties props;
    private final ObjectMapper mapper;
    private final Environment env;
    private volatile boolean unavailable;

    public SimulatedPspGateway(MerchantPayProperties props, ObjectMapper mapper, Environment env) {
        this.props = props;
        this.mapper = mapper;
        this.env = env;
        String secret = props.psp().simulated().webhookSecret();
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("MERCHANTPAY_PSP_WEBHOOK_SECRET absent ou trop court (32 caractères min).");
        }
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }

    // ------------------------------------------------------------------ Port PspGateway

    @Override
    public String providerCode() {
        return "SIMULATED";
    }

    @Override
    public PspInitiation initiate(PspInitRequest req) {
        if (unavailable) {
            throw new PspUnavailableException("Le PSP ne répond pas (panne simulée).");
        }
        String pspRef = "SIM-" + References.random(10);
        sessions.put(pspRef, new Session(pspRef, req));
        return new PspInitiation(pspRef, props.publicBaseUrl() + "/#/psp/" + pspRef);
    }

    @Override
    public PspStatusResult getStatus(String pspReference) {
        if (unavailable) {
            throw new PspUnavailableException("Le PSP ne répond pas (panne simulée).");
        }
        Session s = require(pspReference);
        synchronized (s) {
            s.expireIfDue();
            return new PspStatusResult(s.pspReference, s.status, s.amount, s.pspTransactionId, s.payerAliasMasked,
                    s.completedAt, s.failureReason);
        }
    }

    @Override
    public void cancel(String pspReference) {
        Session s = sessions.get(pspReference);
        if (s != null) {
            synchronized (s) {
                if (s.status == PspPaymentStatus.PENDING) {
                    s.status = s.expiresAt.isBefore(Instant.now()) ? PspPaymentStatus.EXPIRED : PspPaymentStatus.CANCELLED;
                }
            }
        }
    }

    @Override
    public PspNotification verifyAndParse(HttpHeaders headers, String rawBody) {
        String tsHeader = headers.getFirst(HEADER_TIMESTAMP);
        String signature = headers.getFirst(HEADER_SIGNATURE);
        if (tsHeader == null || signature == null) {
            throw new InvalidNotificationException("En-têtes de signature absents");
        }
        long ts;
        try {
            ts = Long.parseLong(tsHeader);
        } catch (NumberFormatException e) {
            throw new InvalidNotificationException("Horodatage invalide");
        }
        long drift = Math.abs(Instant.now().getEpochSecond() - ts);
        if (drift > props.psp().webhookToleranceSeconds()) {
            throw new InvalidNotificationException("Notification trop ancienne ou datée dans le futur");
        }
        if (!HmacSigner.verify(props.psp().simulated().webhookSecret(), ts, rawBody, signature)) {
            throw new InvalidNotificationException("Signature HMAC invalide");
        }
        try {
            JsonNode n = mapper.readTree(rawBody);
            return new PspNotification(n.path("eventId").asText(), n.path("pspReference").asText(),
                    PspPaymentStatus.valueOf(n.path("status").asText()), n.path("amount").asLong(),
                    Instant.parse(n.path("occurredAt").asText()));
        } catch (JsonProcessingException | IllegalArgumentException | java.time.format.DateTimeParseException e) {
            throw new InvalidNotificationException("Corps de notification illisible");
        }
    }

    // ------------------------------------------------------------------ Parcours client simulé

    public enum Outcome { SUCCEEDED, FAILED }

    public enum DeliveryKind { NORMAL, REPLAY, FORGED }

    public record Delivery(String eventId, DeliveryKind kind, Integer httpStatus, Instant at, String note) {
    }

    public record SessionView(String pspReference, String merchantReference, String merchantName, long amount,
            String currency, String description, PspPaymentStatus status, Instant expiresAt,
            String payerAliasMasked, List<Delivery> deliveries) {
    }

    public SessionView view(String pspReference) {
        Session s = require(pspReference);
        synchronized (s) {
            s.expireIfDue();
            return s.view();
        }
    }

    /** Le client valide (ou échoue) son paiement dans le parcours sécurisé du PSP. */
    public SessionView customerPay(String pspReference, Outcome outcome, String payerAlias, boolean notify) {
        Session s = require(pspReference);
        String body;
        synchronized (s) {
            s.expireIfDue();
            if (s.status != PspPaymentStatus.PENDING) {
                throw new IllegalStateException("Paiement impossible : la session est " + s.status);
            }
            s.status = outcome == Outcome.SUCCEEDED ? PspPaymentStatus.SUCCEEDED : PspPaymentStatus.FAILED;
            s.completedAt = Instant.now();
            s.payerAliasMasked = mask(payerAlias);
            if (outcome == Outcome.SUCCEEDED) {
                s.pspTransactionId = "SIMTX-" + References.random(12);
            } else {
                s.failureReason = "Paiement refusé par l'établissement du payeur (simulation)";
            }
            s.lastEventId = "evt_" + UUID.randomUUID();
            body = s.notificationBody(s.lastEventId, s.status, mapper);
            s.lastBody = body;
        }
        if (notify) {
            deliver(s, s.lastEventId, body, DeliveryKind.NORMAL, props.psp().simulated().webhookSecret());
        } else {
            s.addDelivery(new Delivery(s.lastEventId, DeliveryKind.NORMAL, null, Instant.now(),
                    "Notification volontairement perdue : le backend devra réconcilier par consultation du statut"));
        }
        return view(pspReference);
    }

    /** Renvoie la dernière notification à l'identique (même eventId) : test d'idempotence. */
    public SessionView replayLastNotification(String pspReference) {
        Session s = require(pspReference);
        if (s.lastBody == null) {
            throw new IllegalStateException("Aucune notification à rejouer");
        }
        deliver(s, s.lastEventId, s.lastBody, DeliveryKind.REPLAY, props.psp().simulated().webhookSecret());
        return view(pspReference);
    }

    /** Envoie une fausse notification de succès signée avec une mauvaise clé : test de sécurité. */
    public SessionView sendForgedNotification(String pspReference) {
        Session s = require(pspReference);
        String eventId = "evt_forged_" + UUID.randomUUID();
        String body;
        synchronized (s) {
            body = s.notificationBody(eventId, PspPaymentStatus.SUCCEEDED, mapper);
        }
        deliver(s, eventId, body, DeliveryKind.FORGED, "cle-de-l-attaquant-" + UUID.randomUUID());
        return view(pspReference);
    }

    public boolean isUnavailable() {
        return unavailable;
    }

    public void setUnavailable(boolean unavailable) {
        this.unavailable = unavailable;
    }

    // ------------------------------------------------------------------ Interne

    private void deliver(Session s, String eventId, String body, DeliveryKind kind, String secret) {
        Runnable task = () -> {
            long ts = Instant.now().getEpochSecond();
            Integer status;
            String note;
            try {
                status = http.post().uri(webhookUrl())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HEADER_TIMESTAMP, Long.toString(ts))
                        .header(HEADER_SIGNATURE, HmacSigner.sign(secret, ts, body))
                        .body(body)
                        .retrieve().toBodilessEntity().getStatusCode().value();
                note = "Notification acceptée";
            } catch (RestClientResponseException e) {
                status = e.getStatusCode().value();
                note = "Notification refusée par le backend";
            } catch (Exception e) {
                status = null;
                note = "Backend injoignable : " + e.getClass().getSimpleName();
                log.warn("Webhook simulé non délivré : {}", e.getMessage());
            }
            s.addDelivery(new Delivery(eventId, kind, status, Instant.now(), note));
        };
        if (props.psp().simulated().asyncWebhook()) {
            scheduler.schedule(task, props.psp().simulated().webhookDelayMs(), TimeUnit.MILLISECONDS);
        } else {
            task.run();
        }
    }

    private String webhookUrl() {
        String port = env.getProperty("local.server.port", env.getProperty("server.port", "8080"));
        return "http://localhost:" + port + "/api/v1/webhooks/psp";
    }

    private Session require(String pspReference) {
        Session s = sessions.get(pspReference);
        if (s == null) {
            throw new java.util.NoSuchElementException("Session PSP inconnue");
        }
        return s;
    }

    static String mask(String alias) {
        if (alias == null || alias.isBlank()) {
            return null;
        }
        String a = alias.replace(" ", "");
        if (a.length() <= 4) {
            return "****";
        }
        return a.substring(0, Math.min(6, a.length() - 2)) + "****" + a.substring(a.length() - 2);
    }

    private static final class Session {
        final String pspReference;
        final String merchantReference;
        final String merchantName;
        final long amount;
        final String currency;
        final String description;
        final Instant expiresAt;
        PspPaymentStatus status = PspPaymentStatus.PENDING;
        String pspTransactionId;
        String payerAliasMasked;
        Instant completedAt;
        String failureReason;
        String lastEventId;
        String lastBody;
        final List<Delivery> deliveries = new ArrayList<>();

        Session(String pspReference, PspInitRequest req) {
            this.pspReference = pspReference;
            this.merchantReference = req.merchantReference();
            this.merchantName = req.merchantName();
            this.amount = req.amount();
            this.currency = req.currency();
            this.description = req.description();
            this.expiresAt = req.expiresAt();
        }

        void expireIfDue() {
            if (status == PspPaymentStatus.PENDING && Instant.now().isAfter(expiresAt)) {
                status = PspPaymentStatus.EXPIRED;
            }
        }

        synchronized void addDelivery(Delivery d) {
            deliveries.add(d);
        }

        SessionView view() {
            return new SessionView(pspReference, merchantReference, merchantName, amount, currency, description,
                    status, expiresAt, payerAliasMasked, List.copyOf(deliveries));
        }

        String notificationBody(String eventId, PspPaymentStatus st, ObjectMapper mapper) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("eventId", eventId);
            m.put("pspReference", pspReference);
            m.put("merchantReference", merchantReference);
            m.put("status", st.name());
            m.put("amount", amount);
            m.put("currency", currency);
            m.put("occurredAt", Instant.now().toString());
            try {
                return mapper.writeValueAsString(m);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
