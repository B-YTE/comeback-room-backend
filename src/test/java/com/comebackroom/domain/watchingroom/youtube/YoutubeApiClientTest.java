package com.comebackroom.domain.watchingroom.youtube;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

// @Retryable 은 스프링이 만든 객체에서만 동작하므로, 작은 스프링(TestConfig)을 띄워 테스트
@SpringJUnitConfig(YoutubeApiClientTest.TestConfig.class)
public class YoutubeApiClientTest {

    private static final String VIDEO_ID = "ive001";

    @MockitoBean
    private YoutubeApi youtubeApi;

    @Autowired
    private YoutubeApiClient client;

    @Test
    @DisplayName("items 가 비어 있어도 응답을 그대로 돌려준다")
    void fetchVideoWithEmptyItems_returnsResponseAsIs() {
        // given
        YoutubeVideoListResponse response = new YoutubeVideoListResponse(List.of());
        when(youtubeApi.getVideos(any(), any(), any())).thenReturn(response);

        // when
        YoutubeVideoListResponse result = client.fetchVideo(VIDEO_ID);

        // then
        assertThat(result).isSameAs(response);
        verify(youtubeApi, times(1)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("유튜브가 503 응답을 주면 한 번 더 시도한 뒤 일시적 실패 예외를 던진다")
    void fetchVideoWithRepeated503_retriesOnceAndThrowsTransient() {
        // given
        when(youtubeApi.getVideos(any(), any(), any()))
                .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE));

        // when & then
        assertThatThrownBy(() -> client.fetchVideo(VIDEO_ID))
                .isInstanceOf(YoutubeTransientException.class);
        verify(youtubeApi, times(2)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("연결 오류 시 한 번 더 시도한 뒤 일시적 실패 예외를 던진다")
    void fetchVideoWithRepeatedIoError_retriesOnceAndThrowsTransient() {
        // given
        when(youtubeApi.getVideos(any(), any(), any()))
                .thenThrow(new ResourceAccessException("I/O error", new IOException("connect timed out")));

        // when & then
        assertThatThrownBy(() -> client.fetchVideo(VIDEO_ID))
                .isInstanceOf(YoutubeTransientException.class);
        verify(youtubeApi, times(2)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("503 응답을 받아도 재시도에서 성공하면 응답을 돌려준다")
    void fetchVideoWithFirst503ThenSuccess_returnsResponseAfterRetry() {
        // given
        YoutubeVideoListResponse response = new YoutubeVideoListResponse(List.of());
        when(youtubeApi.getVideos(any(), any(), any()))
                .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE))
                .thenReturn(response);

        // when
        YoutubeVideoListResponse result = client.fetchVideo(VIDEO_ID);

        // then
        assertThat(result).isSameAs(response);
        verify(youtubeApi, times(2)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("유튜브가 403 응답으로 거절하면 재시도 없이 영구 실패 예외를 던진다")
    void fetchVideoWith403_doesNotRetryAndThrowsPermanent() {
        // given
        when(youtubeApi.getVideos(any(), any(), any()))
                .thenThrow(new HttpClientErrorException(HttpStatus.FORBIDDEN));

        // when & then
        assertThatThrownBy(() -> client.fetchVideo(VIDEO_ID))
                .isInstanceOf(YoutubeApiException.class)
                .isNotInstanceOf(YoutubeTransientException.class);
        verify(youtubeApi, times(1)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("유튜브가 429 응답을 주면 재시도 없이 영구 실패 예외를 던진다")
    void fetchVideoWith429_doesNotRetryAndThrowsPermanent() {
        // given
        when(youtubeApi.getVideos(any(), any(), any()))
                .thenThrow(new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS));

        // when & then
        assertThatThrownBy(() -> client.fetchVideo(VIDEO_ID))
                .isInstanceOf(YoutubeApiException.class)
                .isNotInstanceOf(YoutubeTransientException.class);
        verify(youtubeApi, times(1)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("응답을 읽지 못하면 재시도 없이 영구 실패 예외를 던진다")
    void fetchVideoWithUnreadableResponse_doesNotRetryAndThrowsPermanent() {
        // given
        when(youtubeApi.getVideos(any(), any(), any()))
                .thenThrow(new RestClientException("응답을 읽을 수 없음"));

        // when & then
        assertThatThrownBy(() -> client.fetchVideo(VIDEO_ID))
                .isInstanceOf(YoutubeApiException.class)
                .isNotInstanceOf(YoutubeTransientException.class);
        verify(youtubeApi, times(1)).getVideos(any(), any(), any());
    }

    @Test
    @DisplayName("응답 본문이 null이면 재시도 없이 영구 실패 예외를 던진다")
    void fetchVideoWithNullBody_doesNotRetryAndThrowsPermanent() {
        // given
        when(youtubeApi.getVideos(any(), any(), any())).thenReturn(null);

        // when & then
        assertThatThrownBy(() -> client.fetchVideo(VIDEO_ID))
                .isInstanceOf(YoutubeApiException.class)
                .isNotInstanceOf(YoutubeTransientException.class);
        verify(youtubeApi, times(1)).getVideos(any(), any(), any());
    }

    // === given ===

    @Configuration
    @EnableResilientMethods
    @Import(YoutubeApiClient.class)
    static class TestConfig {

        @Bean
        YoutubeProperties youtubeProperties() {
            return new YoutubeProperties("test-youtube-api-key");
        }
    }
}