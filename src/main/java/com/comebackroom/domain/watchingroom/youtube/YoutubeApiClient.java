package com.comebackroom.domain.watchingroom.youtube;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

@Slf4j
@Component
@RequiredArgsConstructor
class YoutubeApiClient {

    private static final String PART = "snippet,contentDetails,status";

    private final YoutubeApi youtubeApi;
    private final YoutubeProperties properties;


    // 전체 시도 2번 (처음 시도 1번 + 재시도 1번)
    @Retryable(includes = YoutubeTransientException.class, maxRetries = 1, delay = 300)
    YoutubeVideoListResponse fetchVideo(String videoId) {
        try {
            YoutubeVideoListResponse response = youtubeApi.getVideos(PART, videoId, properties.apiKey());
            if (response == null) {
                log.error("YouTube 응답 본문이 비어 있습니다.");
                throw new YoutubeApiException("YouTube 응답 본문이 비어 있습니다.");
            }
            log.info("YouTube 영상 조회 성공");
            return response;
        } catch (HttpClientErrorException e) {
            // 4xx: 키, 설정, 요청 거절. 확인 필요
            log.warn("YouTube 가 요청을 거절함 status={}", e.getStatusCode().value());
            throw new YoutubeApiException(
                    "YouTube 가 요청을 거절했습니다. status=" + e.getStatusCode().value(), e);
        } catch (HttpServerErrorException | ResourceAccessException e) {
            // 5xx | I/O(연결 실패, 응답 늦음) : 일시적 오류 가능성, 재시도 대상
            log.warn("YouTube 호출이 일시적으로 실패함 type={}", e.getClass().getSimpleName());
            throw new YoutubeTransientException(
                    "YouTube 호출이 일시적으로 실패했습니다. type=" + e.getClass().getSimpleName(), e);
        } catch (RestClientException e) {
            log.error("YouTube 응답을 처리하지 못함 type={}", e.getClass().getSimpleName());
            throw new YoutubeApiException(
                    "YouTube 응답을 처리하지 못했습니다. type=" + e.getClass().getSimpleName(), e);
        }
    }

}
