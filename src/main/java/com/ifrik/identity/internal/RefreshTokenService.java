package com.ifrik.identity.internal;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Hashing;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Jetons de rafraîchissement opaques, stockés hachés, valables 7 jours, avec rotation par famille (ADR 0001) :
 * <ul>
 *   <li>chaque usage consomme le jeton et en émet un nouveau dans la même famille ;</li>
 *   <li>réutilisation d'un jeton consommé depuis moins de 30 s : on renvoie la même nouvelle paire
 *       (deux rafraîchissements simultanés du front) ;</li>
 *   <li>au delà : vol présumé, toute la famille est révoquée.</li>
 * </ul>
 * La paire renvoyée pendant la fenêtre de grâce est gardée en mémoire, ce qui suffit pour une seule instance.
 */
@Service
class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    private final RefreshTokenRepository tokens;
    private final AppUserRepository users;
    private final TokenService tokenService;
    private final JwtProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, GraceEntry> graceCache = new ConcurrentHashMap<>();

    private record GraceEntry(IssuedTokens tokens, Instant expiresAt) {
    }

    RefreshTokenService(RefreshTokenRepository tokens, AppUserRepository users, TokenService tokenService,
            JwtProperties properties, Clock clock) {
        this.tokens = tokens;
        this.users = users;
        this.tokenService = tokenService;
        this.properties = properties;
        this.clock = clock;
    }

    /** Nouvelle famille de jetons, après une connexion ou une inscription. */
    @Transactional
    public IssuedTokens issueNewFamily(AppUser user) {
        return issue(user, UUID.randomUUID(), null).tokens();
    }

    @Transactional(noRollbackFor = ApiException.class)
    public IssuedTokens rotate(String rawToken) {
        String hash = Hashing.sha256(rawToken);
        RefreshToken current = tokens.findByHashForUpdate(hash).orElseThrow(RefreshTokenService::invalid);
        Instant now = clock.instant();
        if (current.getRevokedAt() != null || !current.getExpiresAt().isAfter(now)) {
            throw invalid();
        }
        if (current.getConsumedAt() != null) {
            boolean withinGrace = !now.isAfter(current.getConsumedAt().plus(properties.refreshGracePeriod()));
            if (withinGrace) {
                GraceEntry cached = graceCache.get(hash);
                if (cached != null && cached.expiresAt().isAfter(now)) {
                    return cached.tokens();
                }
                throw invalid();
            }
            log.warn("Réutilisation d'un jeton de rafraîchissement hors fenêtre de grâce : famille {} révoquée",
                    current.getFamilyId());
            tokens.revokeFamily(current.getFamilyId(), now);
            throw invalid();
        }
        AppUser user = users.findById(current.getUserId()).orElseThrow(RefreshTokenService::invalid);
        if (!user.isEnabled()) {
            tokens.revokeFamily(current.getFamilyId(), now);
            throw invalid();
        }
        Issued issued = issue(user, current.getFamilyId(), now);
        current.consume(now, issued.tokenId());
        rememberDuringGrace(hash, issued.tokens(), now);
        return issued.tokens();
    }

    /** Déconnexion : révoque toute la famille du jeton présenté. Sans effet si le jeton est inconnu. */
    @Transactional
    public void revokeFamilyOf(String rawToken) {
        tokens.findByTokenHash(Hashing.sha256(rawToken))
                .ifPresent(t -> tokens.revokeFamily(t.getFamilyId(), clock.instant()));
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        tokens.revokeAllForUser(userId, clock.instant());
    }

    @Transactional
    public int purgeExpiredBefore(Instant cutoff) {
        return tokens.deleteExpiredBefore(cutoff);
    }

    void clearMemory() {
        graceCache.clear();
    }

    private record Issued(IssuedTokens tokens, UUID tokenId) {
    }

    private Issued issue(AppUser user, UUID familyId, Instant at) {
        Instant now = at == null ? clock.instant() : at;
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = now.plus(properties.refreshTokenTtl());
        RefreshToken token = new RefreshToken(user.getId(), familyId, Hashing.sha256(raw), now, expiresAt);
        tokens.save(token);
        TokenService.AccessToken access = tokenService.issueAccessToken(user);
        IssuedTokens issued = new IssuedTokens(access.value(), access.expiresAt(), raw, expiresAt, user.getId(),
                user.getDisplayName(), user.getRole());
        return new Issued(issued, token.getId());
    }

    private void rememberDuringGrace(String consumedHash, IssuedTokens issued, Instant now) {
        graceCache.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
        graceCache.put(consumedHash, new GraceEntry(issued, now.plus(properties.refreshGracePeriod())));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        graceCache.remove(consumedHash);
                    }
                }
            });
        }
    }

    private static ApiException invalid() {
        return new ApiException(ErrorCode.INVALID_REFRESH_TOKEN);
    }
}
