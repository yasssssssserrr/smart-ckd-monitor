package de.ibourk.ckd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibourk.ckd.CkdProperties.Cds;
import de.ibourk.ckd.CkdProperties.TrustedIssuer;
import java.util.List;
import org.junit.jupiter.api.Test;

class CkdPropertiesTest {

    private static final TrustedIssuer EHR = new TrustedIssuer("https://ehr.example", "https://ehr.example/jwks.json");

    @Test
    void verificationIsOffByDefaultAndNeedsNoSetup() {
        assertThat(new Cds(false, null, List.of()).verifyJwt()).isFalse();
    }

    @Test
    void verificationNeedsThePublicBaseUrl() {
        assertThatThrownBy(() -> new Cds(true, " ", List.of(EHR))).hasMessageContaining("public-base-url");
    }

    @Test
    void verificationNeedsATrustedIssuer() {
        assertThatThrownBy(() -> new Cds(true, "https://cds.example", List.of())).hasMessageContaining("trusted-issuers");
    }

    @Test
    void keysAreOnlyFetchedOverHttpsOrFromLoopback() {
        assertThatThrownBy(() -> new TrustedIssuer("i", "http://ehr.example/jwks.json")).hasMessageContaining("https");
        assertThat(new TrustedIssuer("i", "http://localhost:9000/jwks.json").jwksUri()).contains("localhost");
    }
}
