package de.tum.cit.aet.usermanagement.service;

import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.service.JwtService;
import de.tum.cit.aet.core.util.StringUtil;
import de.tum.cit.aet.usermanagement.dto.auth.PasskeyActionTokenDTO;
import de.tum.cit.aet.usermanagement.dto.auth.PasskeyDTO;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.stereotype.Service;

/**
 * Keycloak-backed passkey (WebAuthn) operations for TUM staff in the {@code tumidpldap} realm.
 *
 * Applicant authentication (registration, email/password, OTP, Google/Apple) and applicant passkeys are
 * handled internally by DocApply and no longer involve Keycloak. TUM staff authenticate via keycloak-js
 * (header-bearer tokens refreshed client-side), so this service only brokers their passkey management.
 */
@Slf4j
@Service
public class KeycloakAuthenticationService {

    private final String tumLoginRealm;
    private final String browserClientId;
    private final String appIssuer;
    private final JwtService jwtService;
    private final KeycloakUserService keycloakUserService;

    public KeycloakAuthenticationService(
        @Value("${keycloak.tum-login-realm}") String tumLoginRealm,
        @Value("${keycloak.client-id}") String browserClientId,
        @Value("${app.token.issuer}") String appIssuer,
        JwtService jwtService,
        KeycloakUserService keycloakUserService
    ) {
        this.tumLoginRealm = tumLoginRealm;
        this.browserClientId = browserClientId;
        this.appIssuer = appIssuer;
        this.jwtService = jwtService;
        this.keycloakUserService = keycloakUserService;
    }

    /**
     * Creates a short-lived bridge token the client uses to perform Keycloak passkey actions.
     *
     * @param jwt the user's current access token as a JWT
     * @return DTO with realm, client ID, token value and expiry for passkey actions
     * @throws EntityNotFoundException if the token is one of an app session, which has no Keycloak account
     */
    public PasskeyActionTokenDTO createPasskeyActionToken(Jwt jwt) {
        if (appIssuer.equals(jwt.getClaimAsString(JwtClaimNames.ISS))) {
            throw new EntityNotFoundException("Passkey actions in Keycloak are only available to TUM accounts");
        }
        return new PasskeyActionTokenDTO(tumLoginRealm, getPasskeyClientId(jwt), jwt.getTokenValue(), jwtService.secondsUntilExpiry(jwt));
    }

    /**
     * Lists the user's Keycloak credentials filtered to passkey credentials only.
     *
     * @param jwt the user's current access token as a JWT
     * @return list of passkey credentials projected as DTOs
     */
    public List<PasskeyDTO> listPasskeys(Jwt jwt) {
        return keycloakUserService.getCredentials(jwt.getSubject()).stream().filter(this::isPasskeyCredential).map(PasskeyDTO::of).toList();
    }

    /**
     * Removes a passkey credential from the user's Keycloak account.
     *
     * @param jwt          the user's current access token as a JWT
     * @param credentialId the ID of the credential to remove
     * @throws EntityNotFoundException if the user has no passkey with this ID
     */
    public void removePasskey(Jwt jwt, String credentialId) {
        if (
            listPasskeys(jwt)
                .stream()
                .noneMatch(passkey -> passkey.id().equals(credentialId))
        ) {
            throw new EntityNotFoundException("Passkey not found");
        }
        keycloakUserService.removeCredential(jwt.getSubject(), credentialId);
    }

    private String getPasskeyClientId(Jwt jwt) {
        String authorizedParty = jwtService.getAuthorizedParty(jwt);
        return StringUtil.isBlank(authorizedParty) ? browserClientId : authorizedParty;
    }

    private boolean isPasskeyCredential(CredentialRepresentation credential) {
        String type = credential.getType();
        return "webauthn-passwordless".equalsIgnoreCase(type) || "webauthn".equalsIgnoreCase(type);
    }
}
