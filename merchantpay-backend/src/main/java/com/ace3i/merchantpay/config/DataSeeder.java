package com.ace3i.merchantpay.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.ace3i.merchantpay.auth.Role;
import com.ace3i.merchantpay.auth.Role.RoleRepository;
import com.ace3i.merchantpay.auth.User;
import com.ace3i.merchantpay.auth.User.UserRepository;
import com.ace3i.merchantpay.merchant.MerchantCategory;
import com.ace3i.merchantpay.merchant.MerchantService;

/**
 * Crée le compte administrateur (si configuré) et, en profil dev, un marchand de démonstration.
 * Les identifiants viennent de la configuration / de l'environnement, jamais du code.
 */
@Component
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final MerchantPayProperties props;
    private final UserRepository users;
    private final RoleRepository roles;
    private final MerchantService merchants;
    private final PasswordEncoder encoder;

    public DataSeeder(MerchantPayProperties props, UserRepository users, RoleRepository roles,
            MerchantService merchants, PasswordEncoder encoder) {
        this.props = props;
        this.users = users;
        this.roles = roles;
        this.merchants = merchants;
        this.encoder = encoder;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seed() {
        var admin = props.admin();
        if (admin != null && notBlank(admin.email()) && notBlank(admin.password())
                && !users.existsByEmailIgnoreCase(admin.email())) {
            users.save(new User(admin.email(), encoder.encode(admin.password()), "Administrateur MerchantPay", null,
                    roles.findByCode(Role.ADMIN).orElseThrow()));
            log.info("Compte administrateur créé : {}", admin.email());
        }
        var demo = props.demo();
        if (props.demoSeedEnabled() && notBlank(demo.email()) && notBlank(demo.password())
                && !users.existsByEmailIgnoreCase(demo.email())) {
            User u = users.save(new User(demo.email(), encoder.encode(demo.password()), "Akossiwa Mensah",
                    "+22890000000", roles.findByCode(Role.MERCHANT).orElseThrow()));
            merchants.createFor(u, "Boutique Akwaba", MerchantCategory.COMMERCE, "+22890000000", "Lomé");
            log.info("Marchand de démonstration créé : {}", demo.email());
        }
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
