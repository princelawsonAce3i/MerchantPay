package com.ace3i.merchantpay.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration typée de MerchantPay. Les secrets proviennent exclusivement de l'environnement.
 */
@ConfigurationProperties("merchantpay")
public record MerchantPayProperties(
        String publicBaseUrl,
        Security security,
        Payment payment,
        Psp psp,
        Admin admin,
        Demo demo) {

    public record Security(String jwtSecret, long jwtTtlMinutes, List<String> corsAllowedOrigins) {
    }

    public record Payment(long defaultTtlSeconds, long maxAmount, long expirationJobIntervalMs) {
    }

    public record Psp(String provider, long webhookToleranceSeconds, Simulated simulated, Pispi pispi) {

        /** Sandbox PI-SPI (BCEAO). Toutes les valeurs viennent de l'environnement. */
        public record Pispi(String tokenUrl, String apiBaseUrl, String clientId, String clientSecret, String apiKey) {

            public boolean configured() {
                return notBlank(tokenUrl) && notBlank(apiBaseUrl) && notBlank(clientId) && notBlank(clientSecret)
                        && notBlank(apiKey);
            }

            @Override
            public String toString() {
                return "Pispi[tokenUrl=" + tokenUrl + ", apiBaseUrl=" + apiBaseUrl + ", secrets=<masqués>]";
            }

            private static boolean notBlank(String s) {
                return s != null && !s.isBlank();
            }
        }

        public record Simulated(String webhookSecret, long webhookDelayMs, boolean asyncWebhook) {
        }
    }

    public record Admin(String email, String password) {
    }

    public record Demo(boolean seed, String email, String password) {
    }

    public boolean demoSeedEnabled() {
        return demo != null && demo.seed();
    }
}
