package com.ace3i.merchantpay.psp.pispi;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Supervision de la connexion au sandbox PI-SPI (réservé ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/pispi")
@Tag(name = "Administration")
public class PiSpiAdminController {

    private final PiSpiClient client;

    public PiSpiAdminController(PiSpiClient client) {
        this.client = client;
    }

    @GetMapping("/status")
    @Operation(summary = "Teste la connexion réelle au sandbox PI-SPI (jeton OAuth2 + lectures). Aucune écriture.")
    public PiSpiClient.ConnectionStatus status() {
        return client.check();
    }
}
