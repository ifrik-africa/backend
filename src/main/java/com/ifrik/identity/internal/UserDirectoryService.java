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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Transactional(readOnly = true)
class UserDirectoryService implements UserDirectory {

    private static final Logger log = LoggerFactory.getLogger(UserDirectoryService.class);
    static final int MIN_PASSWORD_LENGTH = 8;
    static final int MAX_PASSWORD_LENGTH = 72;

    private final AppUserRepository users;
    private final IdentityProvider provider;

    UserDirectoryService(AppUserRepository users, IdentityProvider provider) {
        this.users = users;
        this.provider = provider;
    }

    /** Active ou désactive un compte ; la désactivation ferme aussi ses sessions Keycloak. */
    @Transactional
    public UserSummary setEnabled(UUID id, boolean enabled, Long version, UUID actorId) {
        AppUser user = users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable."));
        com.ifrik.shared.Versions.check(version, user.getVersion());
        if (!enabled && id.equals(actorId)) {
            throw ApiException.validation("enabled", "Vous ne pouvez pas désactiver votre propre compte.");
        }
        user.setEnabled(enabled);
        UserSummary updated = users.saveAndFlush(user).toSummary();
        if (updated.canSignIn()) {
            provider.setEnabled(id, enabled);
        }
        return updated;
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
    public Optional<UserSummary> findByPhone(String phone) {
        return users.findByPhone(Phones.normalize(phone)).map(AppUser::toSummary);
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
        String email = Emails.normalize(newUser.email());
        String phone = Phones.normalize(newUser.phone());
        String displayName = newUser.displayName() == null ? "" : newUser.displayName().strip();
        List<FieldIssue> issues = new ArrayList<>();
        if (email == null || email.isEmpty() || email.length() > 254 || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            issues.add(FieldIssue.invalid("email", "Adresse e-mail invalide."));
        }
        checkPhoneAndName(phone, displayName, issues);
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
        UUID id = provider.create(new IdentityProvider.NewIdentity(email, phone, displayName, password));
        deleteFromProviderOnRollback(id);
        return save(new AppUser(id, email, phone, displayName, newUser.role(), newUser.createdBy()));
    }

    @Override
    @Transactional
    public UserSummary createCounterClient(String rawPhone, String rawDisplayName, UUID createdBy) {
        String phone = Phones.normalize(rawPhone);
        String displayName = rawDisplayName == null ? "" : rawDisplayName.strip();
        List<FieldIssue> issues = new ArrayList<>();
        checkPhoneAndName(phone, displayName, issues);
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        if (users.existsByPhone(phone)) {
            throw new ApiException(ErrorCode.PHONE_ALREADY_USED,
                    "Un client existe déjà avec ce numéro : recherchez sa fiche au lieu d'en créer une.");
        }
        return save(new AppUser(UUID.randomUUID(), null, phone, displayName, Role.CLIENT, createdBy));
    }

    @Override
    @Transactional
    public UserSummary renameCounterClient(UUID id, String displayName) {
        AppUser user = users.findById(id).orElseThrow(() -> ApiException.notFound("Client introuvable."));
        if (user.getEmail() == null) {
            user.setDisplayName(displayName);
        }
        return users.saveAndFlush(user).toSummary();
    }

    private static void checkPhoneAndName(String phone, String displayName, List<FieldIssue> issues) {
        if (!Phones.isValid(phone)) {
            issues.add(FieldIssue.invalid("phone", "Numéro de téléphone invalide : format international attendu (ex. +23566000000)."));
        }
        if (displayName.isEmpty() || displayName.length() > 120) {
            issues.add(FieldIssue.invalid("displayName", "Le nom est obligatoire (120 caractères au plus)."));
        }
    }

    private UserSummary save(AppUser user) {
        try {
            return users.saveAndFlush(user).toSummary();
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

    /** Keycloak ne suit pas notre transaction : si elle échoue, on y supprime le compte qui vient d'être créé. */
    private void deleteFromProviderOnRollback(UUID id) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        provider.delete(id);
                    } catch (RuntimeException e) {
                        log.error("Compte {} à supprimer à la main dans Keycloak", id, e);
                    }
                }
            }
        });
    }
}
