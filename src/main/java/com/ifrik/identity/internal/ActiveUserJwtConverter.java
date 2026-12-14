package com.ifrik.identity.internal;

import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Convertit le claim {@code roles} en autorités ROLE_* et refuse un jeton dont le compte n'existe plus
 * ou est désactivé. Après une remise à zéro de la démo, les anciens jetons sont donc refusés tout de suite.
 */
class ActiveUserJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final JwtAuthenticationConverter delegate = new JwtAuthenticationConverter();
    private final AppUserRepository users;

    ActiveUserJwtConverter(AppUserRepository users) {
        this.users = users;
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");
        delegate.setJwtGrantedAuthoritiesConverter(authorities);
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException e) {
            throw new InvalidBearerTokenException("Sujet du jeton invalide");
        }
        if (!users.existsByIdAndEnabledTrue(userId)) {
            throw new InvalidBearerTokenException("Compte inconnu ou désactivé");
        }
        return delegate.convert(jwt);
    }
}
