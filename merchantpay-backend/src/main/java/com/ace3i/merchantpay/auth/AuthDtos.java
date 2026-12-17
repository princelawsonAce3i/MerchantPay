package com.ace3i.merchantpay.auth;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ace3i.merchantpay.merchant.MerchantCategory;
import com.ace3i.merchantpay.merchant.MerchantDtos.MerchantResponse;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).*$",
                    message = "doit contenir une majuscule, une minuscule et un chiffre") String password,
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Pattern(regexp = "^(\\+228)?[0-9]{8}$", message = "numéro togolais attendu (8 chiffres)")
            String phone,
            @NotBlank @Size(max = 150) String businessName,
            @NotNull MerchantCategory category,
            @Size(max = 80) String city) {
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    }

    public record UserSummary(UUID id, String email, String fullName, List<String> roles) {
    }

    public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UserSummary user,
            MerchantResponse merchant) {
    }
}
