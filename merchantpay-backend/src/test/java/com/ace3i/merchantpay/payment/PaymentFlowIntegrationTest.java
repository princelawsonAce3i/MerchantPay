package com.ace3i.merchantpay.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.ace3i.merchantpay.audit.AuditService;
import com.ace3i.merchantpay.payment.PaymentRequest.PaymentRequestRepository;
import com.ace3i.merchantpay.payment.PaymentTransaction.PaymentTransactionRepository;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Tests de parcours de bout en bout sur un vrai serveur HTTP : API marchand, PSP simulé et webhooks signés.
 * Chaque test correspond à un critère d'acceptation de docs/01-note-de-cadrage.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PaymentFlowIntegrationTest {

    @Autowired TestRestTemplate rest;
    @Autowired PaymentRequestRepository requests;
    @Autowired PaymentTransactionRepository transactions;
    @Autowired PaymentService paymentService;
    @Autowired AuditService audit;
    @Autowired PlatformTransactionManager txManager;

    // ------------------------------------------------------------------ CA-01, CA-02, CA-03, CA-07

    @Test
    void parcoursCompletDePaiementReussi() {
        String token = registerMerchant();

        // CA-07 : deux envois avec la même clé = une seule demande
        ResponseEntity<JsonNode> first = createPayment(token, 7500, "idem-" + UUID.randomUUID());
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode pr = first.getBody();
        assertThat(pr.get("status").asText()).isEqualTo("PENDING");
        assertThat(pr.get("reference").asText()).startsWith("MP-");
        assertThat(pr.get("qrImage").asText()).startsWith("data:image/png;base64,");
        assertThat(pr.get("qrPayload").asText()).endsWith("/#/pay/" + pr.get("reference").asText());

        // Le client scanne et vérifie le marchand et le montant (CA-01)
        JsonNode view = rest.getForObject("/api/v1/public/pay/" + pr.get("reference").asText(), JsonNode.class);
        assertThat(view.get("merchantName").asText()).isEqualTo("Pharmacie du Test");
        assertThat(view.get("amount").asLong()).isEqualTo(7500);
        String pspRef = view.get("pspReference").asText();
        assertThat(pspRef).isEqualTo(pr.get("pspReference").asText());

        // Le client paie dans le parcours du PSP -> notification signée -> re-confirmation (CA-02)
        JsonNode session = pspPay(pspRef, "SUCCEEDED", true).getBody();
        assertThat(session.get("deliveries").get(0).get("httpStatus").asInt()).isEqualTo(200);

        JsonNode after = get(token, "/api/v1/payment-requests/" + pr.get("id").asText()).getBody();
        assertThat(after.get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(after.get("receiptAvailable").asBoolean()).isTrue();

        JsonNode receipt = get(token, "/api/v1/payment-requests/" + pr.get("id").asText() + "/receipt").getBody();
        assertThat(receipt.get("amount").asLong()).isEqualTo(7500);
        assertThat(receipt.get("receiptNumber").asText()).startsWith("TX-");
        assertThat(receipt.get("payerAliasMasked").asText()).contains("****");

        JsonNode notifs = get(token, "/api/v1/notifications").getBody();
        assertThat(notifs.get("unread").asLong()).isEqualTo(1);
        assertThat(notifs.get("items").get(0).get("title").asText()).isEqualTo("Paiement reçu");

        JsonNode dash = get(token, "/api/v1/dashboard/summary").getBody();
        assertThat(dash.get("confirmedTotal").asLong()).isEqualTo(7500);
        assertThat(dash.get("confirmedToday").asLong()).isEqualTo(7500);
        assertThat(dash.get("requestsByStatus").get("SUCCEEDED").asLong()).isEqualTo(1);

        // CA-03 : notification rejouée à l'identique -> aucune transaction supplémentaire
        JsonNode replay = rest.postForObject("/psp-sim/sessions/" + pspRef + "/replay-notification", null, JsonNode.class);
        assertThat(replay.get("deliveries").get(1).get("httpStatus").asInt()).isEqualTo(200);
        UUID prId = UUID.fromString(pr.get("id").asText());
        assertThat(transactions.countByPaymentRequestId(prId)).isEqualTo(1);
        assertThat(audit.latest(50)).anyMatch(a -> a.getAction().equals("WEBHOOK_DUPLICATE"));
    }

    @Test
    void memeCleIdempotenceRenvoieLaMemeDemande() {
        String token = registerMerchant();
        String key = "idem-" + UUID.randomUUID();
        JsonNode a = createPayment(token, 2000, key).getBody();
        JsonNode b = createPayment(token, 2000, key).getBody();
        assertThat(b.get("id").asText()).isEqualTo(a.get("id").asText());

        ResponseEntity<JsonNode> mismatch = createPayment(token, 3000, key);
        assertThat(mismatch.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(mismatch.getBody().get("code").asText()).isEqualTo("IDEMPOTENCY_MISMATCH");
    }

    // ------------------------------------------------------------------ CA-04 sécurité des notifications

    @Test
    void notificationFalsifieeEstRejetee() {
        String token = registerMerchant();
        JsonNode pr = createPayment(token, 15000, null).getBody();
        String pspRef = pr.get("pspReference").asText();

        JsonNode session = rest.postForObject("/psp-sim/sessions/" + pspRef + "/forged-notification", null, JsonNode.class);
        assertThat(session.get("deliveries").get(0).get("httpStatus").asInt()).isEqualTo(401);

        // Appel direct sans signature
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> direct = rest.exchange("/api/v1/webhooks/psp", HttpMethod.POST,
                new HttpEntity<>("{\"eventId\":\"x\",\"pspReference\":\"" + pspRef + "\",\"status\":\"SUCCEEDED\"}", h),
                JsonNode.class);
        assertThat(direct.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        JsonNode after = get(token, "/api/v1/payment-requests/" + pr.get("id").asText()).getBody();
        assertThat(after.get("status").asText()).isEqualTo("PENDING");
        assertThat(audit.latest(50)).anyMatch(a -> a.getAction().equals("WEBHOOK_REJECTED"));
    }

    // ------------------------------------------------------------------ CA-06 échec, RG-12 notification perdue

    @Test
    void paiementEchoueSansRecu() {
        String token = registerMerchant();
        JsonNode pr = createPayment(token, 5000, null).getBody();
        pspPay(pr.get("pspReference").asText(), "FAILED", true);

        JsonNode after = get(token, "/api/v1/payment-requests/" + pr.get("id").asText()).getBody();
        assertThat(after.get("status").asText()).isEqualTo("FAILED");
        ResponseEntity<JsonNode> receipt = get(token, "/api/v1/payment-requests/" + pr.get("id").asText() + "/receipt");
        assertThat(receipt.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void notificationPerdueRattrapeeParConsultationDuStatut() {
        String token = registerMerchant();
        JsonNode pr = createPayment(token, 12500, null).getBody();
        pspPay(pr.get("pspReference").asText(), "SUCCEEDED", false); // le PSP ne notifie pas

        JsonNode after = get(token, "/api/v1/payment-requests/" + pr.get("id").asText()).getBody();
        assertThat(after.get("status").asText()).isEqualTo("SUCCEEDED");
    }

    // ------------------------------------------------------------------ CA-05 expiration

    @Test
    void demandeExpireeNePeutPlusEtrePayee() {
        String token = registerMerchant();
        JsonNode pr = createPayment(token, 3000, null).getBody();
        UUID id = UUID.fromString(pr.get("id").asText());
        new TransactionTemplate(txManager).executeWithoutResult(
                s -> requests.findById(id).orElseThrow().forceExpiresAt(Instant.now().minusSeconds(5)));

        paymentService.expireOverdue();

        assertThat(requests.findById(id).orElseThrow().getStatus()).isEqualTo(PaymentRequest.Status.EXPIRED);
        ResponseEntity<JsonNode> late = pspPay(pr.get("pspReference").asText(), "SUCCEEDED", true);
        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode view = rest.getForObject("/api/v1/public/pay/" + pr.get("reference").asText(), JsonNode.class);
        assertThat(view.get("status").asText()).isEqualTo("EXPIRED");
        assertThat(view.has("pspPaymentUrl")).isFalse();
    }

    @Test
    void annulationParLeMarchand() {
        String token = registerMerchant();
        JsonNode pr = createPayment(token, 4000, null).getBody();
        ResponseEntity<JsonNode> cancelled = post(token, "/api/v1/payment-requests/" + pr.get("id").asText() + "/cancel", null);
        assertThat(cancelled.getBody().get("status").asText()).isEqualTo("CANCELLED");
        assertThat(pspPay(pr.get("pspReference").asText(), "SUCCEEDED", true).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    // ------------------------------------------------------------------ CA-08, CA-09, sécurité API

    @Test
    void unMarchandNeVoitPasLesDemandesDUnAutre() {
        String tokenA = registerMerchant();
        String tokenB = registerMerchant();
        JsonNode pr = createPayment(tokenA, 1000, null).getBody();
        assertThat(get(tokenB, "/api/v1/payment-requests/" + pr.get("id").asText()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void marchandSuspenduNePeutPlusEncaisser() {
        String token = registerMerchant();
        String merchantId = get(token, "/api/v1/merchants/me").getBody().get("id").asText();
        String admin = login("admin@test.local", "Admin@Test2026");

        ResponseEntity<JsonNode> suspended = post(admin, "/api/v1/admin/merchants/" + merchantId + "/status",
                Map.of("status", "SUSPENDED", "reason", "test"));
        assertThat(suspended.getBody().get("status").asText()).isEqualTo("SUSPENDED");

        ResponseEntity<JsonNode> refused = createPayment(token, 1000, null);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(refused.getBody().get("code").asText()).isEqualTo("MERCHANT_NOT_ACTIVE");
    }

    @Test
    void controlesDAccesEtValidation() {
        assertThat(rest.getForEntity("/api/v1/payment-requests", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        String token = registerMerchant();
        assertThat(get(token, "/api/v1/admin/merchants").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> zero = createPayment(token, 0, null);
        assertThat(zero.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(zero.getBody().get("errors").has("amount")).isTrue();

        ResponseEntity<JsonNode> tooHigh = createPayment(token, 5_000_001, null);
        assertThat(tooHigh.getBody().get("code").asText()).isEqualTo("AMOUNT_TOO_HIGH");

        ResponseEntity<JsonNode> badLogin = rest.postForEntity("/api/v1/auth/login",
                Map.of("email", "inconnu@test.local", "password", "Mauvais1"), JsonNode.class);
        assertThat(badLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void pspIndisponibleALInitialisation() {
        String token = registerMerchant();
        rest.put("/psp-sim/config", Map.of("unavailable", true));
        try {
            JsonNode pr = createPayment(token, 2500, null).getBody();
            assertThat(pr.get("status").asText()).isEqualTo("FAILED");
            assertThat(pr.get("failureReason").asText()).contains("PSP indisponible");
        } finally {
            rest.put("/psp-sim/config", Map.of("unavailable", false));
        }
    }

    // ------------------------------------------------------------------ Outils

    private String registerMerchant() {
        String email = "marchand-" + UUID.randomUUID() + "@test.local";
        ResponseEntity<JsonNode> r = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "Secret123", "fullName", "Kossi Test", "phone", "90123456",
                "businessName", "Pharmacie du Test", "category", "PHARMACIE", "city", "Lomé"), JsonNode.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return r.getBody().get("accessToken").asText();
    }

    private String login(String email, String password) {
        ResponseEntity<JsonNode> r = rest.postForEntity("/api/v1/auth/login",
                Map.of("email", email, "password", password), JsonNode.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        return r.getBody().get("accessToken").asText();
    }

    private ResponseEntity<JsonNode> createPayment(String token, long amount, String idempotencyKey) {
        HttpHeaders h = auth(token);
        if (idempotencyKey != null) {
            h.add("Idempotency-Key", idempotencyKey);
        }
        return rest.exchange("/api/v1/payment-requests", HttpMethod.POST,
                new HttpEntity<>(Map.of("amount", amount, "description", "Test"), h), JsonNode.class);
    }

    private ResponseEntity<JsonNode> pspPay(String pspRef, String outcome, boolean notify) {
        return rest.postForEntity("/psp-sim/sessions/" + pspRef + "/pay",
                Map.of("outcome", outcome, "payerAlias", "+22891234567", "sendNotification", notify), JsonNode.class);
    }

    private ResponseEntity<JsonNode> get(String token, String url) {
        return rest.exchange(url, HttpMethod.GET, new HttpEntity<>(auth(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String token, String url, Object body) {
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(body, auth(token)), JsonNode.class);
    }

    private static HttpHeaders auth(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }
}
