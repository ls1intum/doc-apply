package de.tum.cit.aet;

import de.tum.cit.aet.core.service.AuthenticationService;
import de.tum.cit.aet.core.service.ImageService;
import de.tum.cit.aet.usermanagement.repository.DeletedUserRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.usermanagement.service.KeycloakAuthenticationService;
import de.tum.cit.aet.usermanagement.service.KeycloakUserService;
import de.tum.cit.aet.usermanagement.service.UserService;
import java.time.Instant;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

@TestConfiguration
public class TestSecurityConfiguration {

    @Bean
    public KeycloakAuthenticationService keycloakAuthenticationService() {
        return Mockito.mock(KeycloakAuthenticationService.class);
    }

    /**
     * A spy rather than a mock, so provisioning rules that only run inside this service — such as
     * refusing to resurrect a deleted account — can be exercised against the real database.
     * Stub with {@code doReturn(...).when(...)}; {@code when(service.x())} would run the real method.
     *
     * @param userService service used to upsert the provisioned user
     * @param deletedUserRepository repository of tombstones for deleted accounts
     * @param appIssuer issuer of the tokens the application signs itself
     * @return a spy wrapping a real {@link AuthenticationService}
     */
    @Bean
    public AuthenticationService authenticationService(
        UserService userService,
        DeletedUserRepository deletedUserRepository,
        @Value("${app.token.issuer}") String appIssuer
    ) {
        return Mockito.spy(new AuthenticationService(userService, deletedUserRepository, appIssuer));
    }

    /**
     * A spy rather than a mock, so behaviour that is only reachable through this service can still be
     * exercised against the real database. Stubbing individual methods works exactly as before;
     * anything left unstubbed now runs for real.
     *
     * @param userRepository                  repository of users
     * @param userResearchGroupRoleRepository repository of the role a user holds in a research group
     * @param researchGroupRepository         repository of research groups
     * @param imageService                    service used to resolve avatars
     * @param passwordEncoder                 encoder used for locally managed passwords
     * @return a spy wrapping a real {@link UserService}
     */
    @Bean
    public UserService userService(
        UserRepository userRepository,
        UserResearchGroupRoleRepository userResearchGroupRoleRepository,
        ResearchGroupRepository researchGroupRepository,
        ImageService imageService,
        PasswordEncoder passwordEncoder
    ) {
        return Mockito.spy(
            new UserService(userRepository, userResearchGroupRoleRepository, researchGroupRepository, imageService, passwordEncoder)
        );
    }

    @Bean
    public KeycloakUserService keycloakUserService() {
        return Mockito.mock(KeycloakUserService.class);
    }

    /**
     * Decodes the tokens the application signs itself for real, so tests can use a session it issued.
     * Any other token stands for one of the identity provider and gets fixed claims.
     *
     * @param appJwtDecoder decoder for tokens the application signs itself
     * @return the decoder for both kinds of tokens
     */
    @Bean
    @Primary
    public JwtDecoder jwtDecoder(@Qualifier("appJwtDecoder") JwtDecoder appJwtDecoder) {
        return token -> {
            try {
                return appJwtDecoder.decode(token);
            } catch (JwtException ex) {
                return identityProviderJwt(token);
            }
        };
    }

    private static Jwt identityProviderJwt(String token) {
        return Jwt.withTokenValue(token)
            .header("alg", "none")
            .claim("email", "authenticated@example.com")
            .claim("preferred_username", "authenticated@example.com")
            .claim("given_name", "Test")
            .claim("family_name", "User")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();
    }
}
