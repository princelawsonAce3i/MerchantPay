package com.ace3i.merchantpay.audit;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Journal des opérations sensibles. Écrit dans une transaction indépendante pour que les
 * tentatives rejetées (webhook invalide, connexion échouée) restent tracées même en cas d'erreur.
 */
@Service
public class AuditService {

    @Repository
    public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
    }

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID actorId, String actorLabel, String action, String entityType, String entityId,
            String details) {
        repository.save(new AuditLog(actorId, actorLabel, action, entityType, entityId, details, currentIp()));
    }

    @Transactional(readOnly = true)
    public List<AuditLog> latest(int limit) {
        return repository.findAll(PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
    }

    private static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }
}
