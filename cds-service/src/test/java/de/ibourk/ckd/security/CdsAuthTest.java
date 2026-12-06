package de.ibourk.ckd.security;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JOSEObjectType;
import de.ibourk.ckd.fhir.TestBundles;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
        "ckd.app-launch-url=https://app.example/launch.html",
        "ckd.cds.verify-jwt=true",
        "ckd.cds.public-base-url=https://cds.example.org/"})
@AutoConfigureMockMvc
class CdsAuthTest {

    static final String ISSUER = "https://ehr.example/";
    private static final String PATH = "/cds-services/ckd-egfr";
    private static final String AUDIENCE = "https://cds.example.org" + PATH;
    private static final String BODY = """
            {"hook":"patient-view","hookInstance":"d1577c69-dfbe-44ad-ba6d-3e05e953b2ea",
             "context":{"userId":"Practitioner/1","patientId":"1"},"prefetch":{"egfr":%s,"uacr":%s}}
            """.formatted(
                    TestBundles.bundle(TestBundles.egfr(80, "2025-01-01")), TestBundles.bundle());

    private static final RSAKey EHR_KEY = newKey("ehr");
    private static final RSAKey OTHER_KEY = newKey("ehr");
    private static final HttpServer JWKS = jwksServer();

    @DynamicPropertySource
    static void issuers(DynamicPropertyRegistry registry) {
        // one list element must come from one property source, so both of its fields are set here
        registry.add("ckd.cds.trusted-issuers[0].issuer", () -> ISSUER);
        registry.add("ckd.cds.trusted-issuers[0].jwks-uri", () -> jwksUrl());
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void acceptsATokenSignedByTheTrustedEhr() throws Exception {
        call(token(EHR_KEY, claims().build())).andExpect(status().isOk());
    }

    @Test
    void rejectsARequestWithoutAToken() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("invalid_token")))
                .andExpect(jsonPath("$.detail").value(containsString("bearer token")));
    }

    @Test
    void rejectsAnExpiredToken() throws Exception {
        Date past = Date.from(Instant.now().minusSeconds(600));
        call(token(EHR_KEY, claims().expirationTime(past).build()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("claims")));
    }

    @Test
    void rejectsATokenMeantForAnotherService() throws Exception {
        call(token(EHR_KEY, claims().audience("https://other.example/cds-services/ckd-egfr").build()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("aud")));
    }

    @Test
    void rejectsATokenSignedWithAnotherKey() throws Exception {
        call(token(OTHER_KEY, claims().build()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("signature")));
    }

    @Test
    void rejectsAnIssuerThatIsNotTrusted() throws Exception {
        call(token(EHR_KEY, claims().issuer("https://evil.example/").build()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("not trusted")));
    }

    @Test
    void rejectsATokenWithoutJti() throws Exception {
        JWTClaimsSet noJti = new JWTClaimsSet.Builder().issuer(ISSUER).audience(AUDIENCE)
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        call(token(EHR_KEY, noJti)).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsAReplayedToken() throws Exception {
        String token = token(EHR_KEY, claims().build());
        call(token).andExpect(status().isOk());
        call(token).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("jti")));
    }

    @Test
    void rejectsAJkuThatIsNotTheConfiguredJwks() throws Exception {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(EHR_KEY.getKeyID())
                .jwkURL(java.net.URI.create("https://evil.example/jwks.json")).build();
        call(sign(new RSASSASigner(EHR_KEY), header, claims().build()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("jku")));
    }

    @Test
    void rejectsASharedSecretToken() throws Exception {
        byte[] secret = new byte[32];
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build();
        call(sign(new MACSigner(secret), header, claims().build())).andExpect(status().isUnauthorized());
    }

    @Test
    void leavesDiscoveryAndPreflightOpen() throws Exception {
        mvc.perform(get("/cds-services")).andExpect(status().isOk());
        mvc.perform(options(PATH).header("Origin", "https://ehr.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk());
    }

    private ResultActions call(String token) throws Exception {
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization", "Bearer " + token));
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer(ISSUER).audience(AUDIENCE).jwtID(UUID.randomUUID().toString())
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)));
    }

    private static String token(RSAKey key, JWTClaimsSet claims) throws Exception {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).type(JOSEObjectType.JWT).build();
        return sign(new RSASSASigner(key), header, claims);
    }

    private static String sign(com.nimbusds.jose.JWSSigner signer, JWSHeader header, JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(header, claims);
        jwt.sign(signer);
        return jwt.serialize();
    }

    private static RSAKey newKey(String id) {
        try {
            return new RSAKeyGenerator(2048).keyID(id).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer jwksServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] jwks = new JWKSet(EHR_KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, jwks.length);
                exchange.getResponseBody().write(jwks);
                exchange.close();
            });
            server.start();
            return server;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String jwksUrl() {
        return "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/jwks.json";
    }
}
