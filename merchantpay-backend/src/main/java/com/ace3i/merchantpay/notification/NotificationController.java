package com.ace3i.merchantpay.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.notification.Notification.NotificationRepository;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    public record NotificationItem(UUID id, String type, String title, String message, boolean read,
            Instant createdAt) {
    }

    public record NotificationList(long unread, List<NotificationItem> items) {
    }

    @Service
    public static class NotificationService {
        private final NotificationRepository repository;

        public NotificationService(NotificationRepository repository) {
            this.repository = repository;
        }

        @Transactional
        public void notify(UUID merchantId, String type, String title, String message) {
            repository.save(new Notification(merchantId, type, title, message));
        }

        @Transactional(readOnly = true)
        public NotificationList list(UUID merchantId) {
            List<NotificationItem> items = repository.findTop50ByMerchantIdOrderByCreatedAtDesc(merchantId).stream()
                    .map(n -> new NotificationItem(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.isRead(),
                            n.getCreatedAt()))
                    .toList();
            return new NotificationList(repository.countByMerchantIdAndReadFalse(merchantId), items);
        }

        @Transactional
        public void markAllRead(UUID merchantId) {
            repository.markAllRead(merchantId);
        }
    }

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Dernières notifications du marchand")
    public NotificationList list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(Actor.from(jwt).requireMerchant());
    }

    @PostMapping("/read-all")
    @Operation(summary = "Marquer toutes les notifications comme lues")
    public NotificationList readAll(@AuthenticationPrincipal Jwt jwt) {
        UUID m = Actor.from(jwt).requireMerchant();
        service.markAllRead(m);
        return service.list(m);
    }
}
