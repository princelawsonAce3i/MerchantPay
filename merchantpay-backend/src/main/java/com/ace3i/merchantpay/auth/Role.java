package com.ace3i.merchantpay.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "roles")
public class Role {

    public static final String MERCHANT = "MERCHANT";
    public static final String ADMIN = "ADMIN";

    @Id
    private UUID id;
    private String code;
    private String label;

    protected Role() {
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getLabel() { return label; }

    public interface RoleRepository extends JpaRepository<Role, UUID> {
        Optional<Role> findByCode(String code);
    }
}
