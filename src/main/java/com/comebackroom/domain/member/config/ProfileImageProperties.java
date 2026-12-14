package com.comebackroom.domain.member.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.profile-image")
public record ProfileImageProperties(String bucket, String region, String baseUrl) {
}
