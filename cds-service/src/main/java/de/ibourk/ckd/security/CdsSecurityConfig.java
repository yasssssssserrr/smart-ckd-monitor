package de.ibourk.ckd.security;

import de.ibourk.ckd.CkdProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Protects the CDS Hooks service endpoints when {@code ckd.cds.verify-jwt} is on. */
@Configuration
@ConditionalOnProperty(name = "ckd.cds.verify-jwt", havingValue = "true")
public class CdsSecurityConfig implements WebMvcConfigurer {

    private final CdsAuthInterceptor interceptor;

    public CdsSecurityConfig(CkdProperties properties) {
        CkdProperties.Cds cds = properties.cds();
        this.interceptor = new CdsAuthInterceptor(new CdsJwtVerifier(cds.trustedIssuers()), cds.publicBaseUrl());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/cds-services/*");
    }
}
