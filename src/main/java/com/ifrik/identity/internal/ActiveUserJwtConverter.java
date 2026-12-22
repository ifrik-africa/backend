package com.ifrik.identity.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Le jeton dit qui est l'utilisateur ; la base IFRIK dit ce qu'il a le droit de faire. Le rôle vient donc de
 * {@code app_user}, jamais du jeton, et un compte absent ou désactivé est refusé tout de suite.
 */
class ActiveUserJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final AppUserRepository users;

    ActiveUserJwtConverter(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException e) {
            throw new InvalidBearerTokenException("Sujet du jeton invalide");
        }
        AppUser user = users.findById(userId).filter(AppUser::isEnabled)
                .orElseThrow(() -> new InvalidBearerTokenException("Compte inconnu ou désactivé"));
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority(user.getRole().authority())),
                userId.toString());
    }
}
