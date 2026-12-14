package com.comebackroom.domain.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties("app.google-oauth")
public record GoogleOAuthProperties(String clientId, String clientSecret, URI callbackUrl, URI frontendUrl) {
    @Override
    public String toString() {
        return "GoogleOAuthProperties[callbackUrl=" + callbackUrl + ", frontendUrl=" + frontendUrl + "]";
    }
}
