package de.tum.cit.aet.core.service;

import de.tum.cit.aet.core.util.CookieUtils;
import de.tum.cit.aet.usermanagement.domain.DeletedUser;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.DeletedUserRepository;
import de.tum.cit.aet.usermanagement.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuthenticationService {

    private final UserService userService;
    private final DeletedUserRepository deletedUserRepository;
    private final String appIssuer;

    public AuthenticationService(
        UserService userService,
        DeletedUserRepository deletedUserRepository,
        @Value("${app.token.issuer}") String appIssuer
    ) {
        this.userService = userService;
        this.deletedUserRepository = deletedUserRepository;
        this.appIssuer = appIssuer;
    }

    /**
     * Provisions a user from the JWT claims and assigns the default APPLICANT role if missing.
     * If the user already exists, basic fields are updated. Returns the managed entity.
     *
     * A deleted account is not provisioned again from a token that predates its deletion, since
     * that token outlives the row and would otherwise recreate it on the very next request. Signing
     * in again is a different matter and is allowed: the fresh token clears the deletion marker.
     *
     * Refusing such a token also expires the session cookies on the current response, since the
     * browser would otherwise present them forever and be refused every time, including on the
     * endpoint that would have cleared them.
     *
     * A token that DocApply issued itself only identifies an account that already exists. Its claims are
     * copies of stored values and never change the account, and it is refused once the account belongs to
     * a TUM member or holds a staff role, because those sign in through Keycloak.
     *
     * @param jwt The decoded JWT token.
     * @return the existing or newly created {@link User} entity
     * @throws InvalidBearerTokenException if the account was deleted after this token was issued or may not use it
     */
    @Transactional
    public User provisionUserIfMissing(Jwt jwt) {
        // 1) Refuse a token that was already in the user's hands when their account was deleted.
        UUID userId = parseSubject(jwt);
        Optional<DeletedUser> tombstone = deletedUserRepository.findById(userId);
        if (tombstone.isPresent()) {
            if (!isIssuedAfterDeletion(jwt, tombstone.get())) {
                clearSessionCookies();
                throw new InvalidBearerTokenException("The account behind this token was deleted.");
            }
            // 2) A newer token means the person signed in again, so let the account come back.
            deletedUserRepository.delete(tombstone.get());
        }

        // 3) A token of our own only refreshes the activity of an account that may still use it.
        if (appIssuer.equals(jwt.getClaimAsString(JwtClaimNames.ISS))) {
            if (userService.findAppAccount(userId).isEmpty()) {
                clearSessionCookies();
                throw new InvalidBearerTokenException("This account cannot use a DocApply session.");
            }
            return userService.upsertUser(jwt.getSubject(), null, null, null);
        }

        // 4) Provision from the claims of the identity provider as usual.
        String email = jwt.getClaimAsString("email");
        String givenName = jwt.getClaimAsString("given_name");
        String familyName = jwt.getClaimAsString("family_name");
        return userService.upsertUser(jwt.getSubject(), email, givenName, familyName);
    }

    private static UUID parseSubject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new InvalidBearerTokenException("The token does not name a user.", ex);
        }
    }

    /**
     * Expires the cookies carrying an applicant session, so the next request arrives without one.
     */
    private void clearSessionCookies() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletResponse response = attributes == null ? null : attributes.getResponse();
        if (response != null) {
            CookieUtils.setAuthCookies(response, null);
        }
    }

    /**
     * Whether the person signed in after the account was deleted. The identity provider names the time of
     * the sign-in, which a silent token refresh keeps; without it the time of issue counts. A token with
     * neither cannot be placed on either side of the deletion, so it counts as the older one.
     *
     * @param jwt       the token presented with the request
     * @param tombstone the record of when the account was deleted
     * @return true when the token is newer than the deletion
     */
    private boolean isIssuedAfterDeletion(Jwt jwt, DeletedUser tombstone) {
        Instant signedInAt = Optional.ofNullable(jwt.getClaimAsInstant("auth_time")).orElse(jwt.getIssuedAt());
        return signedInAt != null && signedInAt.isAfter(tombstone.getDeletedAt().toInstant(ZoneOffset.UTC));
    }
}
