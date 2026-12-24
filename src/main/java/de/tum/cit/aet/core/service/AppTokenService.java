package de.tum.cit.aet.core.service;

import de.tum.cit.aet.core.dto.AppTokenProperties;
import de.tum.cit.aet.core.exception.UnauthorizedException;
import de.tum.cit.aet.usermanagement.domain.AppRefreshToken;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.dto.auth.AuthResponseDTO;
import de.tum.cit.aet.usermanagement.repository.AppRefreshTokenRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.service.UserService;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Mints and validates the JWTs that DocApply issues for applicants (replacing Keycloak token exchange
 * for the external-login realm). Access and refresh tokens are RS256-signed with the application's own
 * key; refresh tokens are additionally tracked in {@link AppRefreshTokenRepository} so they can be
 * revoked on logout and rotated (with replay detection) on use.
 *
 * Access-token claims are kept compatible with the existing resource-server pipeline: {@code sub} is the
 * local {@link User#getUserId()} (consumed by {@code CurrentUserService} and {@code AuthenticationService}),
 * plus {@code email}, {@code given_name}, {@code family_name} and {@code azp}.
 */
@Slf4j
@Service
public class AppTokenService {

    private static final String CLAIM_TYPE = "typ";
    private static final String CLAIM_AZP = "azp";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";

    /**
     * How long a successful rotation stays cached so a second use of the just-rotated token returns the same
     * successor instead of being treated as replay. Absorbs browser races (a refresh cancelled by a page
     * reload, or focus/visibility refreshes firing before the new cookie is stored) without weakening genuine
     * theft detection, which still fires once the window elapses.
     */
    private static final long ROTATION_REPLAY_GRACE_SECONDS = 30;

    private final JwtEncoder appJwtEncoder;
    private final JwtDecoder appRefreshTokenDecoder;
    private final AppRefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final ConcurrentMap<String, CompletableFuture<AuthResponseDTO>> inFlightRefreshes = new ConcurrentHashMap<>();
    private final ScheduledExecutorService rotationCacheEvictor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "app-token-rotation-evictor");
        thread.setDaemon(true);
        return thread;
    });

    private final TransactionTemplate transactionTemplate;
    private final String issuer;
    private final String kid;
    private final String azp;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;

    public AppTokenService(
        JwtEncoder appJwtEncoder,
        @Qualifier("appRefreshTokenDecoder") JwtDecoder appRefreshTokenDecoder,
        AppRefreshTokenRepository refreshTokenRepository,
        UserRepository userRepository,
        UserService userService,
        PlatformTransactionManager transactionManager,
        AppTokenProperties properties
    ) {
        this.appJwtEncoder = appJwtEncoder;
        this.appRefreshTokenDecoder = appRefreshTokenDecoder;
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.userService = userService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.issuer = properties.issuer();
        this.kid = properties.kid();
        this.azp = properties.azp();
        this.accessTtlSeconds = properties.accessTtlSeconds();
        this.refreshTtlSeconds = properties.refreshTtlSeconds();
    }

    /**
     * Issues a fresh access + refresh token pair for the given (already-provisioned) user and records the
     * refresh token's id so it can later be revoked.
     *
     * @param user the local user to authenticate; must have a {@code userId}
     * @return tokens and their lifetimes, shaped for {@code CookieUtils.setAuthCookies}
     * @throws UnauthorizedException if the user is a TUM member or holds a staff role and must use Keycloak
     */
    public AuthResponseDTO issueFor(User user) {
        if (!userService.isAppAccount(user)) {
            log.warn("Refusing an app session for user {}, who signs in through Keycloak", user.getUserId());
            throw new UnauthorizedException("Please sign in with your TUM account");
        }
        Instant now = Instant.now();
        String accessToken = mintAccessToken(user, now);
        String refreshJti = UUID.randomUUID().toString();
        String refreshToken = mintRefreshToken(user, refreshJti, now);

        AppRefreshToken record = new AppRefreshToken();
        record.setJti(refreshJti);
        record.setUserId(user.getUserId());
        record.setCreatedAt(now);
        record.setExpiresAt(now.plusSeconds(refreshTtlSeconds));
        refreshTokenRepository.save(record);

        return new AuthResponseDTO(accessToken, refreshToken, accessTtlSeconds, refreshTtlSeconds);
    }

    /**
     * Validates a refresh token and rotates it: the presented token is atomically revoked and a new pair is
     * issued. Reuse of an already-revoked token (or losing the atomic claim) is treated as theft and revokes
     * every active token for that user.
     *
     * A successful rotation is cached per token for {@link #ROTATION_REPLAY_GRACE_SECONDS}, so any further use
     * of the SAME token within that window returns the identical successor pair rather than tripping replay
     * detection. This de-duplicates both truly concurrent calls and the common browser race where a client
     * rotates but fails to persist the new token (a refresh cancelled by a page reload, or a focus/visibility
     * refresh firing before the new cookie is stored). Genuine reuse after the window still revokes the family.
     *
     * @param refreshToken the refresh token from the client's cookie
     * @return a freshly issued token pair
     * @throws UnauthorizedException if the token is invalid, expired, unknown, or revoked
     */
    public AuthResponseDTO refresh(String refreshToken) {
        CompletableFuture<AuthResponseDTO> pending = new CompletableFuture<>();
        CompletableFuture<AuthResponseDTO> inFlight = inFlightRefreshes.putIfAbsent(refreshToken, pending);
        if (inFlight != null) {
            return awaitInFlight(inFlight);
        }
        try {
            AuthResponseDTO result = transactionTemplate
                .execute(status -> rotate(refreshToken))
                .orElseThrow(() -> refuseReplay(refreshToken));
            pending.complete(result);
            rotationCacheEvictor.schedule(
                () -> inFlightRefreshes.remove(refreshToken, pending),
                ROTATION_REPLAY_GRACE_SECONDS,
                TimeUnit.SECONDS
            );
            return result;
        } catch (RuntimeException ex) {
            pending.completeExceptionally(ex);
            inFlightRefreshes.remove(refreshToken, pending);
            throw ex;
        }
    }

    @PreDestroy
    void shutdownRotationCacheEvictor() {
        rotationCacheEvictor.shutdownNow();
    }

    /**
     * Revokes every session of the user behind a replayed refresh token. This runs after the rotation has
     * finished, in a transaction of its own, so the refusal that follows cannot roll the revocation back.
     *
     * @param refreshToken the token that was used again
     * @return the refusal to throw
     */
    private UnauthorizedException refuseReplay(String refreshToken) {
        UUID userId = parseSubject(decodeRefreshToken(refreshToken));
        transactionTemplate.executeWithoutResult(status -> refreshTokenRepository.revokeAllForUser(userId));
        log.warn("Refresh token replay detected for user {}; revoked all sessions", userId);
        return new UnauthorizedException("Refresh token already used");
    }

    /**
     * Revokes the presented refresh token and issues its successor.
     *
     * @param refreshToken the token to rotate
     * @return the new token pair, or empty when the token had already been used
     */
    private Optional<AuthResponseDTO> rotate(String refreshToken) {
        Jwt jwt = decodeRefreshToken(refreshToken);
        String jti = jwt.getId();
        UUID userId = parseSubject(jwt);

        AppRefreshToken record = refreshTokenRepository.findById(jti).orElseThrow(() -> new UnauthorizedException("Unknown refresh token"));

        if (record.isRevoked() || refreshTokenRepository.revokeIfActive(jti) == 0) {
            return Optional.empty();
        }

        User user = userRepository.findById(userId).orElseThrow(() -> new UnauthorizedException("User no longer exists"));
        return Optional.of(issueFor(user));
    }

    private AuthResponseDTO awaitInFlight(CompletableFuture<AuthResponseDTO> inFlight) {
        try {
            return inFlight.join();
        } catch (CompletionException ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new UnauthorizedException("Refresh failed", cause);
        }
    }

    /**
     * Revokes the given refresh token (logout). No-op if the token is invalid or already revoked.
     *
     * @param refreshToken the refresh token to revoke
     */
    @Transactional
    public void revoke(String refreshToken) {
        try {
            Jwt jwt = decodeRefreshToken(refreshToken);
            refreshTokenRepository.revokeIfActive(jwt.getId());
        } catch (UnauthorizedException ex) {
            log.debug("Ignoring revoke of invalid refresh token: {}", ex.getMessage());
        }
    }

    /**
     * Ends every session of a user, for example before a new one is issued after the credentials changed.
     *
     * @param userId the user whose sessions should end
     */
    @Transactional
    public void endAllSessions(UUID userId) {
        refreshTokenRepository.deleteAllForUser(userId);
    }

    /**
     * Removes the records of expired refresh tokens once a day.
     */
    @Scheduled(cron = "${app.token.cleanup-cron:0 47 3 * * *}", zone = "UTC")
    @Transactional
    public void deleteExpiredRefreshTokens() {
        log.info("Removed {} expired refresh tokens", refreshTokenRepository.deleteExpired(Instant.now()));
    }

    /**
     * @return the configured issuer URI used for app-minted tokens
     */
    public String getIssuer() {
        return issuer;
    }

    private String mintAccessToken(User user, Instant now) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(user.getUserId().toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(accessTtlSeconds))
            .id(UUID.randomUUID().toString())
            .claim(CLAIM_AZP, azp)
            .claim(CLAIM_TYPE, TYPE_ACCESS)
            .claim("email", Objects.requireNonNullElse(user.getEmail(), ""))
            .claim("given_name", Objects.requireNonNullElse(user.getFirstName(), ""))
            .claim("family_name", Objects.requireNonNullElse(user.getLastName(), ""))
            .build();
        return encode(claims);
    }

    private String mintRefreshToken(User user, String jti, Instant now) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(user.getUserId().toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(refreshTtlSeconds))
            .id(jti)
            .claim(CLAIM_AZP, azp)
            .claim(CLAIM_TYPE, TYPE_REFRESH)
            .build();
        return encode(claims);
    }

    private String encode(JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(kid).build();
        return appJwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private Jwt decodeRefreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new UnauthorizedException("Missing refresh token");
        }
        Jwt jwt;
        try {
            jwt = appRefreshTokenDecoder.decode(refreshToken);
        } catch (JwtException ex) {
            throw new UnauthorizedException("Invalid refresh token", ex);
        }
        if (!TYPE_REFRESH.equals(jwt.getClaimAsString(CLAIM_TYPE))) {
            throw new UnauthorizedException("Token is not a refresh token");
        }
        return jwt;
    }

    private UUID parseSubject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new UnauthorizedException("Refresh token has an invalid subject", ex);
        }
    }
}
