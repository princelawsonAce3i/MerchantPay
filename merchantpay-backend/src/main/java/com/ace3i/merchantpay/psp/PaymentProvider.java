package com.ace3i.merchantpay.psp;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "payment_providers")
public class PaymentProvider {

    @Id
    private UUID id;
    private String code;
    private String name;
    private String environment;
    private boolean active;

    protected PaymentProvider() {
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getEnvironment() { return environment; }
    public boolean isActive() { return active; }

    public interface PaymentProviderRepository extends JpaRepository<PaymentProvider, UUID> {
        Optional<PaymentProvider> findByCode(String code);
    }
}
