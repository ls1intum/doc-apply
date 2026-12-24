package de.tum.cit.aet.core.security;

import de.tum.cit.aet.core.service.AuthenticationService;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Converts a JWT into an authenticated Spring Security user with authorities based on the database roles.
 */
@Component
public class CustomJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final AuthenticationService authenticationService;

    public CustomJwtAuthenticationConverter(AuthenticationService authenticationService) {
        this.authenticationService = authenticationService;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        User user = authenticationService.provisionUserIfMissing(jwt);

        List<String> roles = user
            .getResearchGroupRoles()
            .stream()
            .filter(UserResearchGroupRole::isEffective)
            .map(r -> r.getRole().name())
            .toList();

        Collection<GrantedAuthority> authorities = roles
            .stream()
            .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
            .collect(Collectors.toList());

        return new JwtAuthenticationToken(jwt, authorities);
    }
}
