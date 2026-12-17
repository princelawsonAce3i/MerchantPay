package com.ace3i.merchantpay.psp;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Empêche de démarrer avec le fournisseur PI-SPI tant que son adaptateur n'existe pas.
 * Règle projet : ne jamais supposer un endpoint non documenté.
 */
@Configuration
@ConditionalOnProperty(name = "merchantpay.psp.provider", havingValue = "PISPI")
public class PspGatewayGuard {

    @Bean
    PspGateway pispiGateway() {
        throw new IllegalStateException("Adaptateur PI-SPI non implémenté : la documentation officielle de l'API "
                + "Business doit d'abord être consultée (voir docs/03-backlog-risques.md, I-01 à I-05). "
                + "Utilisez merchantpay.psp.provider=SIMULATED.");
    }
}
