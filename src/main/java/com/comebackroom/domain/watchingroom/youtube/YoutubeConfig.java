package com.comebackroom.domain.watchingroom.youtube;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration
@EnableConfigurationProperties(YoutubeProperties.class)
@ImportHttpServices(group = "youtube", types = YoutubeApi.class)
public class YoutubeConfig {
}
