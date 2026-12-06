package de.ibourk.ckd.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.BadJWTException;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import de.ibourk.ckd.CkdProperties.TrustedIssuer;
import java.net.MalformedURLException;
import java.net.URI;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Verifies the JWT an EHR signs its CDS Hooks requests with (CDS Hooks 2.0, Security and Safety):
 * <ul>
 *   <li>signed with RS256/384/512 or ES256/384, never {@code none} or a shared-secret algorithm;</li>
 *   <li>{@code iss} is a trusted EHR, and the signature checks against that EHR's configured JWKS;</li>
 *   <li>{@code aud} is the URL of the service endpoint that was called;</li>
 *   <li>{@code exp}, {@code iat} and {@code jti} are present, the token has not expired, and its {@code jti} was not
 *       seen before.</li>
 * </ul>
 * A {@code jku} header is only accepted if it names the JWKS configured for the issuer; it is never fetched.
 */
public final class CdsJwtVerifier {

    private static final Set<JWSAlgorithm> ALGORITHMS = Set.of(
            JWSAlgorithm.RS256, JWSAlgorithm.RS384, JWSAlgorithm.RS512, JWSAlgorithm.ES256, JWSAlgorithm.ES384);
    private static final Set<String> REQUIRED_CLAIMS = Set.of("iss", "aud", "exp", "iat", "jti");
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);
    private static final int JWKS_TIMEOUT_MILLIS = 2_000;
    private static final int JWKS_SIZE_LIMIT_BYTES = 100_000;

    /** Why a token was refused; the message is safe to return to the caller. */
    public static final class JwtRejectedException extends Exception {
        JwtRejectedException(String message) {
            super(message);
        }
    }

    private record Issuer(String jwksUri, DefaultJWTProcessor<SecurityContext> processor) {
    }

    private final Map<String, Issuer> issuers;
    /**
     * jti → when the token stops being valid.
     * shortcut: in memory, so a replay against another instance is not caught; share it (Redis) when scaled out.
     */
    private final Map<String, Instant> seenTokens = new ConcurrentHashMap<>();

    public CdsJwtVerifier(List<TrustedIssuer> trusted) {
        this.issuers = trusted.stream().collect(Collectors.toUnmodifiableMap(TrustedIssuer::issuer, CdsJwtVerifier::issuer));
    }

    /** @param audience the URL of the endpoint that was called */
    public void verify(String token, String audience) throws JwtRejectedException {
        SignedJWT jwt;
        String issuerName;
        try {
            jwt = SignedJWT.parse(token);
            issuerName = jwt.getJWTClaimsSet().getIssuer();
        } catch (ParseException e) {
            throw new JwtRejectedException("The bearer token is not a signed JWT");
        }
        Issuer issuer = issuers.get(issuerName);
        if (issuer == null) {
            throw new JwtRejectedException("The token issuer is not trusted");
        }
        if (jwt.getHeader().getJWKURL() != null && !jwt.getHeader().getJWKURL().toString().equals(issuer.jwksUri())) {
            throw new JwtRejectedException("The token's jku is not the JWKS configured for its issuer");
        }
        JWTClaimsSet claims = verifySignature(jwt, issuer);
        verifyClaims(claims, issuerName, audience);
        rejectReplay(claims);
    }

    private static JWTClaimsSet verifySignature(SignedJWT jwt, Issuer issuer) throws JwtRejectedException {
        try {
            return issuer.processor().process(jwt, null);
        } catch (BadJOSEException e) {
            throw new JwtRejectedException("The token signature is not valid: " + e.getMessage());
        } catch (JOSEException e) {
            // the JWKS could not be fetched or the key does not fit: the caller cannot fix this
            throw new JwtRejectedException("The token signature could not be verified");
        }
    }

    private static void verifyClaims(JWTClaimsSet claims, String issuerName, String audience) throws JwtRejectedException {
        JWTClaimsSet exact = new JWTClaimsSet.Builder().issuer(issuerName).build();
        DefaultJWTClaimsVerifier<SecurityContext> verifier =
                new DefaultJWTClaimsVerifier<>(Set.of(audience), exact, REQUIRED_CLAIMS, Set.of());
        verifier.setMaxClockSkew((int) CLOCK_SKEW.toSeconds());
        try {
            verifier.verify(claims, null);
        } catch (BadJWTException e) {
            throw new JwtRejectedException("The token claims are not valid: " + e.getMessage());
        }
        Date issuedAt = claims.getIssueTime();
        if (issuedAt.toInstant().isAfter(Instant.now().plus(CLOCK_SKEW))) {
            throw new JwtRejectedException("The token was issued in the future");
        }
    }

    private void rejectReplay(JWTClaimsSet claims) throws JwtRejectedException {
        Instant now = Instant.now();
        seenTokens.values().removeIf(validUntil -> validUntil.isBefore(now));
        Instant validUntil = claims.getExpirationTime().toInstant().plus(CLOCK_SKEW);
        if (seenTokens.putIfAbsent(claims.getJWTID(), validUntil) != null) {
            throw new JwtRejectedException("The token was already used (jti)");
        }
    }

    private static Issuer issuer(TrustedIssuer trusted) {
        try {
            JWKSource<SecurityContext> keys = JWKSourceBuilder.create(
                    URI.create(trusted.jwksUri()).toURL(),
                    new DefaultResourceRetriever(JWKS_TIMEOUT_MILLIS, JWKS_TIMEOUT_MILLIS, JWKS_SIZE_LIMIT_BYTES)).build();
            DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
            processor.setJWSKeySelector(new JWSVerificationKeySelector<>(ALGORITHMS, keys));
            // the claims are checked per request, against the audience of the endpoint called
            processor.setJWTClaimsSetVerifier((claims, context) -> { });
            return new Issuer(trusted.jwksUri(), processor);
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("Not a URL: " + trusted.jwksUri(), e);
        }
    }
}
