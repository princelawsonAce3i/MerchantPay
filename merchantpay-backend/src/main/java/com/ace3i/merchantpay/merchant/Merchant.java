package com.ace3i.merchantpay.merchant;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "merchants")
public class Merchant {

    public enum Status { PENDING_VERIFICATION, ACTIVE, SUSPENDED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, unique = true)
    private UUID ownerUserId;
    @Column(nullable = false, unique = true)
    private String merchantCode;
    @Column(nullable = false)
    private String businessName;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MerchantCategory category;
    @Column(nullable = false)
    private String phone;
    private String city;
    private String address;
    private String taxId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;

    protected Merchant() {
    }

    public Merchant(UUID ownerUserId, String merchantCode, String businessName, MerchantCategory category,
            String phone, String city) {
        this.ownerUserId = ownerUserId;
        this.merchantCode = merchantCode;
        this.businessName = businessName.trim();
        this.category = category;
        this.phone = phone;
        this.city = city;
        // POC : activation immédiate. En production : PENDING_VERIFICATION jusqu'au contrôle KYC.
        this.status = Status.ACTIVE;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public boolean isActive() {
        return status == Status.ACTIVE;
    }

    public void changeStatus(Status newStatus) {
        this.status = newStatus;
    }

    public void updateProfile(String phone, String city, String address, String taxId) {
        if (phone != null) this.phone = phone;
        if (city != null) this.city = city;
        if (address != null) this.address = address;
        if (taxId != null) this.taxId = taxId;
    }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public String getMerchantCode() { return merchantCode; }
    public String getBusinessName() { return businessName; }
    public MerchantCategory getCategory() { return category; }
    public String getPhone() { return phone; }
    public String getCity() { return city; }
    public String getAddress() { return address; }
    public String getTaxId() { return taxId; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }

    public interface MerchantRepository extends JpaRepository<Merchant, UUID> {
        Optional<Merchant> findByOwnerUserId(UUID ownerUserId);

        boolean existsByMerchantCode(String merchantCode);

        List<Merchant> findAllByOrderByCreatedAtDesc();
    }
}
