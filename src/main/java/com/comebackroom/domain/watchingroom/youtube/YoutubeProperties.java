package com.comebackroom.domain.watchingroom.youtube;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.youtube")
public record YoutubeProperties(
        String apiKey
) {
    public YoutubeProperties {
        apiKey = apiKey == null ? "" : apiKey.trim();
        if (apiKey.isEmpty()) {
            throw new IllegalArgumentException(
                    "설정 'app.youtube.api-key' 값이 비어 있습니다. "
                            + "환경변수 YOUTUBE_API_KEY에 YouTube Data API 키를 설정해 주세요.");
        }
    }

    @Override
    public String toString() {
        return "YoutubeProperties[apiKey=*****]";
    }
}
