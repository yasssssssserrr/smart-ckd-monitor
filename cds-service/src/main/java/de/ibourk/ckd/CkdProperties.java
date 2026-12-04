package de.ibourk.ckd;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param appLaunchUrl launch URL of the SMART app, used for the card links (env: {@code CKD_APP_LAUNCH_URL})
 */
@ConfigurationProperties("ckd")
public record CkdProperties(String appLaunchUrl) {

    public CkdProperties {
        if (appLaunchUrl == null || appLaunchUrl.isBlank()) {
            throw new IllegalArgumentException("ckd.app-launch-url must be set");
        }
    }
}
