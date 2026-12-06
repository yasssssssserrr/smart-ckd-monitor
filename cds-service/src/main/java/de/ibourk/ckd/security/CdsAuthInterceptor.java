package de.ibourk.ckd.security;

import de.ibourk.ckd.security.CdsJwtVerifier.JwtRejectedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.json.JsonMapper;

/** Answers 401 to a CDS Hooks service call that does not carry a valid EHR JWT; other requests pass. */
public final class CdsAuthInterceptor implements HandlerInterceptor {

    private static final Logger LOG = LoggerFactory.getLogger(CdsAuthInterceptor.class);
    private static final String BEARER = "Bearer ";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CdsJwtVerifier verifier;
    private final String publicBaseUrl;

    public CdsAuthInterceptor(CdsJwtVerifier verifier, String publicBaseUrl) {
        this.verifier = verifier;
        this.publicBaseUrl = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        // only service calls are authenticated: discovery stays open, and a CORS preflight carries no credentials
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return reject(response, request, "A bearer token is required");
        }
        try {
            verifier.verify(authorization.substring(BEARER.length()).trim(), publicBaseUrl + request.getRequestURI());
            return true;
        } catch (JwtRejectedException e) {
            return reject(response, request, e.getMessage());
        }
    }

    private static boolean reject(HttpServletResponse response, HttpServletRequest request, String reason) throws IOException {
        LOG.warn("Rejected {} {}: {}", request.getMethod(), request.getRequestURI(), reason);
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(JSON.writeValueAsString(Map.of("error", "unauthorized", "detail", reason)));
        return false;
    }
}
