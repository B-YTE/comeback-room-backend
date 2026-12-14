package com.comebackroom.domain.member.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ProfileImageProperties.class)
public class ProfileImageStorageConfig {

    @Bean
    S3Client profileImageS3Client(ProfileImageProperties properties) {
        return S3Client.builder()
                .region(Region.of(properties.region()))
                .overrideConfiguration(builder -> builder.apiCallTimeout(Duration.ofSeconds(15)))
                .build();
    }

    @Bean
    S3Presigner profileImageS3Presigner(ProfileImageProperties properties) {
        return S3Presigner.builder().region(Region.of(properties.region())).build();
    }
}
