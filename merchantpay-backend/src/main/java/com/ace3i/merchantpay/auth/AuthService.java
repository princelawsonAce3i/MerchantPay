package com.ace3i.merchantpay.auth;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ace3i.merchantpay.audit.AuditService;
import com.ace3i.merchantpay.auth.AuthDtos.AuthResponse;
import com.ace3i.merchantpay.auth.AuthDtos.LoginRequest;
import com.ace3i.merchantpay.auth.AuthDtos.RegisterRequest;
import com.ace3i.merchantpay.auth.AuthDtos.UserSummary;
import com.ace3i.merchantpay.auth.Role.RoleRepository;
import com.ace3i.merchantpay.auth.User.UserRepository;
import com.ace3i.merchantpay.common.ApiException;
import com.ace3i.merchantpay.config.MerchantPayProperties;
import com.ace3i.merchantpay.merchant.Merchant;
import com.ace3i.merchantpay.merchant.MerchantDtos.MerchantResponse;
import com.ace3i.merchantpay.merchant.MerchantService;

@Service
public class AuthService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final MerchantService merchants;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final AuditService audit;
    private final MerchantPayProperties props;

    public AuthService(UserRepository users, RoleRepository roles, MerchantService merchants,
            PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder, AuditService audit, MerchantPayProperties props) {
        this.users = users;
        this.roles = roles;
        this.merchants = merchants;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.audit = audit;
        this.props = props;
        this.dummyHash = passwordEncoder.encode(java.util.UUID.randomUUID().toString());
    }

    private final String dummyHash;

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        if (users.existsByEmailIgnoreCase(req.email())) {
            throw ApiException.conflict("EMAIL_TAKEN", "Un compte existe déjà avec cet e-mail.");
        }
        Role merchantRole = roles.findByCode(Role.MERCHANT).orElseThrow();
        User user = users.save(new User(req.email(), passwordEncoder.encode(req.password()), req.fullName(),
                normalizePhone(req.phone()), merchantRole));
        Merchant merchant = merchants.createFor(user, req.businessName(), req.category(),
                normalizePhone(req.phone()), req.city());
        audit.record(user.getId(), user.getEmail(), "USER_REGISTERED", "merchant", merchant.getId().toString(),
                "Inscription de " + merchant.getBusinessName());
        return issue(user, merchant);
    }

    @Transactional
    public AuthResponse login(LoginRequest req) {
        User user = users.findByEmailIgnoreCase(req.email().trim()).orElse(null);
        // Même message et même coût (BCrypt) que le compte existe ou non : pas d'énumération des comptes.
        boolean ok = user != null && passwordEncoder.matches(req.password(), user.getPasswordHash());
        if (user == null) {
            passwordEncoder.matches(req.password(), dummyHash);
        }
        if (!ok) {
            audit.record(null, req.email(), "LOGIN_FAILED", "user", null, "Identifiants invalides");
            throw ApiException.unauthorized("BAD_CREDENTIALS", "E-mail ou mot de passe incorrect.");
        }
        if (user.getStatus() != User.Status.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Ce compte est désactivé.");
        }
        user.markLoggedIn();
        audit.record(user.getId(), user.getEmail(), "LOGIN_SUCCESS", "user", user.getId().toString(), null);
        Merchant merchant = merchants.findByOwner(user.getId()).orElse(null);
        return issue(user, merchant);
    }

    private AuthResponse issue(User user, Merchant merchant) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(props.security().jwtTtlMinutes(), ChronoUnit.MINUTES);
        List<String> roleCodes = user.getRoles().stream().map(Role::getCode).sorted().toList();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("merchantpay")
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim("email", user.getEmail())
                .claim("roles", roleCodes);
        if (merchant != null) {
            claims.claim("merchantId", merchant.getId().toString());
        }
        String token = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
        return new AuthResponse(token, "Bearer", expiresAt,
                new UserSummary(user.getId(), user.getEmail(), user.getFullName(), roleCodes),
                merchant == null ? null : MerchantResponse.of(merchant));
    }

    static String normalizePhone(String phone) {
        String p = phone.replace(" ", "");
        return p.startsWith("+228") ? p : "+228" + p;
    }
}
