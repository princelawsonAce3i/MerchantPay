package com.ace3i.merchantpay.merchant;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class MerchantDtos {

    private MerchantDtos() {
    }

    public record MerchantResponse(UUID id, String merchantCode, String businessName, MerchantCategory category,
            String phone, String city, String address, String taxId, Merchant.Status status, Instant createdAt) {

        public static MerchantResponse of(Merchant m) {
            return new MerchantResponse(m.getId(), m.getMerchantCode(), m.getBusinessName(), m.getCategory(),
                    m.getPhone(), m.getCity(), m.getAddress(), m.getTaxId(), m.getStatus(), m.getCreatedAt());
        }
    }

    public record UpdateMerchantRequest(
            @Pattern(regexp = "^(\\+228)?[0-9]{8}$", message = "numéro togolais attendu (8 chiffres)") String phone,
            @Size(max = 80) String city,
            @Size(max = 255) String address,
            @Size(max = 40) String taxId) {
    }

    public record ChangeStatusRequest(@NotNull Merchant.Status status, @Size(max = 255) String reason) {
    }
}
