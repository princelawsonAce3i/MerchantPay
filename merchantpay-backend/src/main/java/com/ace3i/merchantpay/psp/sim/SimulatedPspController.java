package com.ace3i.merchantpay.psp.sim;

import java.util.Map;
import java.util.NoSuchElementException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ace3i.merchantpay.psp.sim.SimulatedPspGateway.Outcome;
import com.ace3i.merchantpay.psp.sim.SimulatedPspGateway.SessionView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Simule l'interface du PSP vue par le CLIENT PAYEUR (parcours sécurisé) et des outils de démonstration.
 * N'existe qu'avec le PSP simulé : en sandbox/production, ce rôle est tenu par le PSP lui-même.
 */
@RestController
@RequestMapping("/psp-sim")
@ConditionalOnProperty(name = "merchantpay.psp.provider", havingValue = "SIMULATED", matchIfMissing = true)
@Tag(name = "PSP simulé (démonstration uniquement)")
public class SimulatedPspController {

    private final SimulatedPspGateway psp;

    public SimulatedPspController(SimulatedPspGateway psp) {
        this.psp = psp;
    }

    public record PayRequest(@NotNull Outcome outcome, String payerAlias, Boolean sendNotification) {
    }

    @GetMapping("/sessions/{pspReference}")
    @Operation(summary = "Voir une session de paiement côté PSP")
    public SessionView session(@PathVariable String pspReference) {
        return psp.view(pspReference);
    }

    @PostMapping("/sessions/{pspReference}/pay")
    @Operation(summary = "Le client valide ou échoue le paiement dans le parcours PSP")
    public SessionView pay(@PathVariable String pspReference, @Valid @RequestBody PayRequest req) {
        return psp.customerPay(pspReference, req.outcome(), req.payerAlias(), req.sendNotification() == null || req.sendNotification());
    }

    @PostMapping("/sessions/{pspReference}/replay-notification")
    @Operation(summary = "Rejouer la dernière notification (test d'idempotence)")
    public SessionView replay(@PathVariable String pspReference) {
        return psp.replayLastNotification(pspReference);
    }

    @PostMapping("/sessions/{pspReference}/forged-notification")
    @Operation(summary = "Envoyer une notification falsifiée (test de sécurité)")
    public SessionView forged(@PathVariable String pspReference) {
        return psp.sendForgedNotification(pspReference);
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of("unavailable", psp.isUnavailable());
    }

    @PutMapping("/config")
    @Operation(summary = "Simuler une panne du PSP")
    public Map<String, Object> updateConfig(@RequestBody Map<String, Boolean> body) {
        psp.setUnavailable(Boolean.TRUE.equals(body.get("unavailable")));
        return config();
    }

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail conflict(IllegalStateException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }
}
