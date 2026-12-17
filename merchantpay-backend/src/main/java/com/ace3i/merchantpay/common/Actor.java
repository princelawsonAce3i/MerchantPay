package com.ace3i.merchantpay.common;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Utilisateur authentifié, extrait du jeton JWT. Le merchantId vient du jeton, jamais de la requête.
 */
public record Actor(UUID userId, String email, UUID merchantId) {

    public static Actor from(Jwt jwt) {
        String merchant = jwt.getClaimAsString("merchantId");
        return new Actor(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("email"),
                merchant == null ? null : UUID.fromString(merchant));
    }

    public UUID requireMerchant() {
        if (merchantId == null) {
            throw ApiException.forbidden("NO_MERCHANT", "Aucun marchand n'est associé à ce compte.");
        }
        return merchantId;
    }
}
