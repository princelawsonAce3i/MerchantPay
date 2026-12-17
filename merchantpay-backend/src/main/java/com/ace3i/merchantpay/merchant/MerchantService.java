package com.ace3i.merchantpay.merchant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ace3i.merchantpay.audit.AuditService;
import com.ace3i.merchantpay.auth.User;
import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.common.ApiException;
import com.ace3i.merchantpay.common.References;
import com.ace3i.merchantpay.merchant.Merchant.MerchantRepository;
import com.ace3i.merchantpay.merchant.MerchantDtos.ChangeStatusRequest;
import com.ace3i.merchantpay.merchant.MerchantDtos.UpdateMerchantRequest;

@Service
public class MerchantService {

    private final MerchantRepository repository;
    private final AuditService audit;

    public MerchantService(MerchantRepository repository, AuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    @Transactional
    public Merchant createFor(User owner, String businessName, MerchantCategory category, String phone, String city) {
        String code;
        do {
            code = "MP" + References.digits(6);
        } while (repository.existsByMerchantCode(code));
        return repository.save(new Merchant(owner.getId(), code, businessName, category, phone, city));
    }

    @Transactional(readOnly = true)
    public Optional<Merchant> findByOwner(UUID userId) {
        return repository.findByOwnerUserId(userId);
    }

    @Transactional(readOnly = true)
    public Merchant get(UUID merchantId) {
        return repository.findById(merchantId).orElseThrow(() -> ApiException.notFound("Marchand introuvable."));
    }

    @Transactional
    public Merchant update(Actor actor, UpdateMerchantRequest req) {
        Merchant m = get(actor.requireMerchant());
        m.updateProfile(req.phone(), req.city(), req.address(), req.taxId());
        audit.record(actor.userId(), actor.email(), "MERCHANT_UPDATED", "merchant", m.getId().toString(), null);
        return m;
    }

    @Transactional(readOnly = true)
    public List<Merchant> all() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public Merchant changeStatus(Actor admin, UUID merchantId, ChangeStatusRequest req) {
        Merchant m = get(merchantId);
        Merchant.Status previous = m.getStatus();
        m.changeStatus(req.status());
        audit.record(admin.userId(), admin.email(), "MERCHANT_STATUS_CHANGED", "merchant", m.getId().toString(),
                previous + " -> " + req.status() + (req.reason() == null ? "" : " : " + req.reason()));
        return m;
    }
}
