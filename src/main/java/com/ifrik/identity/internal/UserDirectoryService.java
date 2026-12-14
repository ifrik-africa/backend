package com.ifrik.identity.internal;

import com.ifrik.identity.NewUser;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.DataConstraints;
import com.ifrik.shared.Emails;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.FieldIssue;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Phones;
import com.ifrik.shared.Role;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class UserDirectoryService implements UserDirectory {

    static final int MIN_PASSWORD_LENGTH = 8;
    static final int MAX_PASSWORD_LENGTH = 72;

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;

    UserDirectoryService(AppUserRepository users, PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
    }

    /** Active ou désactive un compte ; la désactivation révoque tous ses jetons de rafraîchissement. */
    @Transactional
    public UserSummary setEnabled(UUID id, boolean enabled, Long version, UUID actorId) {
        AppUser user = users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable."));
        com.ifrik.shared.Versions.check(version, user.getVersion());
        if (!enabled && id.equals(actorId)) {
            throw ApiException.validation("enabled", "Vous ne pouvez pas désactiver votre propre compte.");
        }
        user.setEnabled(enabled);
        if (!enabled) {
            refreshTokens.revokeAllForUser(id);
        }
        return users.saveAndFlush(user).toSummary();
    }

    @Override
    public Optional<UserSummary> find(UUID id) {
        return users.findById(id).map(AppUser::toSummary);
    }

    @Override
    public Map<UUID, UserSummary> findAll(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return users.findAllById(ids).stream().map(AppUser::toSummary)
                .collect(Collectors.toMap(UserSummary::id, Function.identity()));
    }

    @Override
    public Optional<UserSummary> findByEmail(String email) {
        return users.findByEmail(Emails.normalize(email)).map(AppUser::toSummary);
    }

    @Override
    public PageResponse<UserSummary> search(Role role, String query, Pageable pageable) {
        Specification<AppUser> spec = (root, q, cb) -> cb.conjunction();
        if (role != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("role"), role));
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.strip().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, q, cb) -> cb.or(
                    cb.like(cb.lower(root.get("displayName")), like, '\\'),
                    cb.like(root.get("email"), like, '\\'),
                    cb.like(root.get("phone"), like, '\\')));
        }
        return PageResponse.of(users.findAll(spec, pageable), AppUser::toSummary);
    }

    @Override
    @Transactional
    public UserSummary createUser(NewUser newUser) {
        return create(newUser).toSummary();
    }

    /** Crée le compte après avoir normalisé et vérifié e-mail, téléphone, nom et mot de passe. */
    @Transactional
    public AppUser create(NewUser newUser) {
        String email = Emails.normalize(newUser.email());
        String phone = Phones.normalize(newUser.phone());
        String displayName = newUser.displayName() == null ? "" : newUser.displayName().strip();
        List<FieldIssue> issues = new ArrayList<>();
        if (email == null || email.isEmpty() || email.length() > 254 || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            issues.add(FieldIssue.invalid("email", "Adresse e-mail invalide."));
        }
        if (!Phones.isValid(phone)) {
            issues.add(FieldIssue.invalid("phone", "Numéro de téléphone invalide : format international attendu (ex. +23566000000)."));
        }
        if (displayName.isEmpty() || displayName.length() > 120) {
            issues.add(FieldIssue.invalid("displayName", "Le nom est obligatoire (120 caractères au plus)."));
        }
        String password = newUser.rawPassword();
        if (password == null || password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
            issues.add(FieldIssue.invalid("password", "Le mot de passe doit contenir entre " + MIN_PASSWORD_LENGTH
                    + " et " + MAX_PASSWORD_LENGTH + " caractères."));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        if (users.existsByEmail(email)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_USED);
        }
        if (users.existsByPhone(phone)) {
            throw new ApiException(ErrorCode.PHONE_ALREADY_USED);
        }
        AppUser user = new AppUser(email, phone, displayName, passwordEncoder.encode(password), newUser.role(),
                newUser.createdBy());
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            if (DataConstraints.isViolation(e, "uq_app_user_email")) {
                throw new ApiException(ErrorCode.EMAIL_ALREADY_USED);
            }
            if (DataConstraints.isViolation(e, "uq_app_user_phone")) {
                throw new ApiException(ErrorCode.PHONE_ALREADY_USED);
            }
            throw e;
        }
    }
}
