package com.ace3i.merchantpay.merchant;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.merchant.MerchantDtos.MerchantResponse;
import com.ace3i.merchantpay.merchant.MerchantDtos.UpdateMerchantRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/merchants")
@Tag(name = "Marchands")
public class MerchantController {

    private final MerchantService service;

    public MerchantController(MerchantService service) {
        this.service = service;
    }

    @GetMapping("/me")
    @Operation(summary = "Profil du marchand connecté")
    public MerchantResponse me(@AuthenticationPrincipal Jwt jwt) {
        return MerchantResponse.of(service.get(Actor.from(jwt).requireMerchant()));
    }

    @PatchMapping("/me")
    @Operation(summary = "Mettre à jour les informations professionnelles")
    public MerchantResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateMerchantRequest req) {
        return MerchantResponse.of(service.update(Actor.from(jwt), req));
    }
}
