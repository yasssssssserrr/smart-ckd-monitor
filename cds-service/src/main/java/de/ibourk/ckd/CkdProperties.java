package de.ibourk.ckd;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param appLaunchUrl launch URL of the SMART app, used for the card links (env: {@code CKD_APP_LAUNCH_URL})
 * @param cds          how requests from the EHR are authenticated
 */
@ConfigurationProperties("ckd")
public record CkdProperties(String appLaunchUrl, @DefaultValue Cds cds) {

    public CkdProperties {
        if (appLaunchUrl == null || appLaunchUrl.isBlank()) {
            throw new IllegalArgumentException("ckd.app-launch-url must be set");
        }
    }

    /**
     * @param verifyJwt      require the JWT an EHR signs its CDS Hooks requests with (env: {@code CKD_CDS_VERIFY_JWT});
     *                       off by default so that the unauthenticated sandboxes keep working
     * @param publicBaseUrl  the address the EHR calls, without the path, such as {@code https://cds.example.org}: the
     *                       JWT's {@code aud} must be this plus the path of the service (env: {@code CKD_CDS_PUBLIC_BASE_URL})
     * @param trustedIssuers the EHRs that may call the service
     */
    public record Cds(boolean verifyJwt, String publicBaseUrl, @DefaultValue List<TrustedIssuer> trustedIssuers) {

        public Cds {
            trustedIssuers = List.copyOf(trustedIssuers);
            if (verifyJwt && (publicBaseUrl == null || publicBaseUrl.isBlank())) {
                throw new IllegalArgumentException("ckd.cds.public-base-url must be set when ckd.cds.verify-jwt is on");
            }
            if (verifyJwt && trustedIssuers.isEmpty()) {
                throw new IllegalArgumentException("ckd.cds.trusted-issuers must list at least one EHR when ckd.cds.verify-jwt is on");
            }
        }
    }

    /**
     * An EHR the service trusts. The keys are fetched from {@code jwksUri} and nowhere else: a {@code jku} in a token
     * is not followed, because anyone can put any URL in a token (SSRF).
     *
     * @param issuer  the JWT's {@code iss}
     * @param jwksUri where the EHR publishes its JSON Web Key Set; https, or http for a loopback address
     */
    public record TrustedIssuer(String issuer, String jwksUri) {

        public TrustedIssuer {
            if (issuer == null || issuer.isBlank() || jwksUri == null || jwksUri.isBlank()) {
                throw new IllegalArgumentException("a trusted issuer needs an issuer and a jwks-uri");
            }
            URI uri = URI.create(jwksUri);
            boolean loopback = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
            if (!"https".equals(uri.getScheme()) && !(loopback && "http".equals(uri.getScheme()))) {
                throw new IllegalArgumentException("jwks-uri must be https (http only for localhost): " + jwksUri);
            }
        }
    }
}
