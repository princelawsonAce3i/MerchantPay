package com.ace3i.merchantpay.psp.pispi;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.ace3i.merchantpay.config.MerchantPayProperties;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Client du sandbox PI-SPI, limité aux opérations VÉRIFIÉES par appel réel (docs/06-pispi-sandbox-connexion.md) :
 * obtention du jeton OAuth2 (client_credentials) et lectures. Aucune écriture (paiement, demande, webhook) ici.
 * Le jeton et les secrets ne sont jamais journalisés ni renvoyés au client HTTP.
 */
@Component
public class PiSpiClient {

    private static final Logger log = LoggerFactory.getLogger(PiSpiClient.class);
    private static final Duration SAFETY_MARGIN = Duration.ofSeconds(60);

    /** Lectures de contrôle, toutes en GET, vérifiées le 17/12/2026. */
    static final List<String> PROBES = List.of("/webhooks", "/demandes-paiements?size=5", "/paiements-recus?size=5",
            "/paiements-envoyes?size=5", "/comptes/transactions?size=5");

    public record ProbeResult(String path, int httpStatus, Long total, String error, long latencyMs) {
    }

    public record ConnectionStatus(boolean configured, boolean tokenObtained, String tokenUrl, String apiBaseUrl,
            Long tokenExpiresInSeconds, List<String> scopes, List<ProbeResult> probes, String error, Instant checkedAt) {
    }

    private final MerchantPayProperties.Psp.Pispi cfg;
    private final RestClient http = RestClient.builder().requestFactory(timeouts()).build();

    private String cachedToken;
    private Instant cachedTokenExpiry = Instant.EPOCH;
    private long cachedExpiresIn;
    private List<String> cachedScopes = List.of();

    public PiSpiClient(MerchantPayProperties props) {
        this.cfg = props.psp() == null ? null : props.psp().pispi();
    }

    public boolean configured() {
        return cfg != null && cfg.configured();
    }

    /** Contrôle de bout en bout : jeton + lectures. Ne modifie rien chez PI-SPI. */
    public ConnectionStatus check() {
        Instant now = Instant.now();
        if (!configured()) {
            return new ConnectionStatus(false, false, null, null, null, List.of(), List.of(),
                    "Variables PISPI_* absentes de l'environnement.", now);
        }
        String token;
        try {
            token = token();
        } catch (RestClientResponseException e) {
            log.warn("PI-SPI : jeton refusé (HTTP {})", e.getStatusCode().value());
            return new ConnectionStatus(true, false, cfg.tokenUrl(), cfg.apiBaseUrl(), null, List.of(), List.of(),
                    "Jeton refusé : HTTP " + e.getStatusCode().value(), now);
        } catch (RuntimeException e) {
            log.warn("PI-SPI : serveur de jetons injoignable ({})", e.getClass().getSimpleName());
            return new ConnectionStatus(true, false, cfg.tokenUrl(), cfg.apiBaseUrl(), null, List.of(), List.of(),
                    "Serveur de jetons injoignable : " + e.getClass().getSimpleName(), now);
        }
        List<ProbeResult> probes = new ArrayList<>();
        for (String p : PROBES) {
            probes.add(probe(token, p));
        }
        return new ConnectionStatus(true, true, cfg.tokenUrl(), cfg.apiBaseUrl(), cachedExpiresIn, cachedScopes,
                probes, null, now);
    }

    private ProbeResult probe(String token, String path) {
        long start = System.nanoTime();
        try {
            JsonNode body = http.get().uri(base() + path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("x-api-key", cfg.apiKey())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(JsonNode.class);
            Long total = body != null && body.path("meta").has("total") ? body.path("meta").get("total").asLong() : null;
            return new ProbeResult(path, 200, total, null, ms(start));
        } catch (RestClientResponseException e) {
            return new ProbeResult(path, e.getStatusCode().value(), null, summarize(e.getResponseBodyAsString()), ms(start));
        } catch (RuntimeException e) {
            return new ProbeResult(path, 0, null, e.getClass().getSimpleName(), ms(start));
        }
    }

    /** Jeton mis en cache jusqu'à 60 s avant son expiration. */
    synchronized String token() {
        if (cachedToken != null && Instant.now().isBefore(cachedTokenExpiry)) {
            return cachedToken;
        }
        String basic = Base64.getEncoder()
                .encodeToString((cfg.clientId() + ":" + cfg.clientSecret()).getBytes(StandardCharsets.UTF_8));
        JsonNode res = http.post().uri(cfg.tokenUrl())
                .header(HttpHeaders.AUTHORIZATION, "Basic " + basic)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("grant_type=client_credentials")
                .retrieve().body(JsonNode.class);
        if (res == null || !res.hasNonNull("access_token")) {
            throw new IllegalStateException("Réponse de jeton sans access_token");
        }
        cachedToken = res.get("access_token").asText();
        cachedExpiresIn = res.path("expires_in").asLong(0);
        cachedTokenExpiry = Instant.now().plusSeconds(cachedExpiresIn).minus(SAFETY_MARGIN);
        cachedScopes = scopesOf(cachedToken);
        log.info("PI-SPI : jeton obtenu (expire dans {} s, {} scopes)", cachedExpiresIn, cachedScopes.size());
        return cachedToken;
    }

    /** Lit la revendication « scope » du JWT (lecture seule, sans vérification : information d'affichage). */
    private static List<String> scopesOf(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            String json = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            JsonNode node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
            String s = node.path("scope").asText("");
            return s.isBlank() ? List.of() : List.of(s.trim().split("\\s+"));
        } catch (Exception e) {
            return List.of();
        }
    }

    private String base() {
        String b = cfg.apiBaseUrl().trim();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    private static String summarize(String body) {
        if (body == null) {
            return null;
        }
        String s = body.replaceAll("\\s+", " ");
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    private static long ms(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(10));
        f.setReadTimeout(Duration.ofSeconds(20));
        return f;
    }

}
