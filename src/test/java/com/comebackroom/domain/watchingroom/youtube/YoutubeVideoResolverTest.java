package com.comebackroom.domain.watchingroom.youtube;

import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.ContentDetails;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.Item;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.Snippet;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.Status;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.Thumbnail;
import com.comebackroom.global.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
public class YoutubeVideoResolverTest {

    private static final String VIDEO_ID = "ive00000001";
    private static final String WATCH_URL = "https://www.youtube.com/watch?v=" + VIDEO_ID;
    private static final String SHORT_LINK_URL = "https://youtu.be/" + VIDEO_ID;
    private static final String SHORTS_URL = "https://www.youtube.com/shorts/" + VIDEO_ID;
    private static final String FOREIGN_HOST_URL = "https://evil.com/watch?v=" + VIDEO_ID;

    private static final String TITLE = "아이브 LOVE DIVE";
    private static final String DEFAULT_THUMBNAIL_URL = "https://img.example/default.jpg";
    private static final String MEDIUM_THUMBNAIL_URL = "https://img.example/medium.jpg";
    private static final String DURATION = "PT3M7S";
    private static final int DURATION_SECONDS = 187;

    @Mock
    private YoutubeApiClient youtubeApiClient;

    private YoutubeVideoResolver resolver;


    @BeforeEach
    void setUp() {
        resolver = new YoutubeVideoResolver(youtubeApiClient);
    }


    @Test
    @DisplayName("공개된 영상이면 제목, 중간 크기 썸네일, 초 단위 길이로 변환한다")
    void resolvePublicVideo_returnsVideoInfo() {
        // given
        given(youtubeApiClient.fetchVideo(VIDEO_ID))
                .willReturn(videoResponse(true, "public", "none"));

        // when
        VideoInfo result = resolver.resolve(WATCH_URL);

        // then
        assertThat(result.title()).isEqualTo(TITLE);
        assertThat(result.thumbnailUrl()).isEqualTo(MEDIUM_THUMBNAIL_URL);
        assertThat(result.durationSeconds()).isEqualTo(DURATION_SECONDS);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            WATCH_URL + "&t=30s",
            SHORT_LINK_URL + "?si=abc",
            SHORTS_URL
    })
    @DisplayName("주소 모양이 달라도 같은 영상 번호로 유튜브에 조회한다")
    void resolveUrlShapes_fetchesWithSameVideoId(String url) {
        // given
        given(youtubeApiClient.fetchVideo(VIDEO_ID))
                .willReturn(videoResponse(true, "public", "none"));

        // when
        resolver.resolve(url);

        // then
        then(youtubeApiClient).should().fetchVideo(VIDEO_ID);
    }

    @Test
    @DisplayName("유튜브가 아닌 주소는 거부하고, 유튜브에 조회하지 않는다")
    void resolveForeignHost_isRejectedWithoutFetching() {
        // when & then
        assertThatThrownBy(() -> resolver.resolve(FOREIGN_HOST_URL))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.INVALID_YOUTUBE_URL));
        then(youtubeApiClient).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("조회 결과가 비어 있으면 유효하지 않은 영상으로 거부한다")
    void resolveEmptyItems_isRejected() {
        // given
        given(youtubeApiClient.fetchVideo(VIDEO_ID))
                .willReturn(new YoutubeVideoListResponse(List.of()));

        // when & then
        assertThatThrownBy(() -> resolver.resolve(WATCH_URL))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.INVALID_YOUTUBE_URL));
    }

    @ParameterizedTest(name = "임베드 {0}, 공개 상태 {1}, 라이브 {2} → 거부")
    @CsvSource({
            "true, unlisted, none",     // 일부 공개
            "false, public, none",      // 임베드 불가
            "true, public, live"        // 라이브 방송
    })
    @DisplayName("공개 영상이 아니거나 임베드할 수 없거나 라이브이면 거부한다")
    void resolveUnplayableVideo_isRejected(boolean embeddable, String privacyStatus, String liveBroadcastContent) {
        // given
        given(youtubeApiClient.fetchVideo(VIDEO_ID))
                .willReturn(videoResponse(embeddable, privacyStatus, liveBroadcastContent));

        // when & then
        assertThatThrownBy(() -> resolver.resolve(WATCH_URL))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.INVALID_YOUTUBE_URL));
    }

    @Test
    @DisplayName("유튜브 통신에 실패하면 영상 정보 조회 실패로 처리한다")
    void resolveWhenApiFails_isBadGateway() {
        // given
        given(youtubeApiClient.fetchVideo(VIDEO_ID))
                .willThrow(new YoutubeApiException("YouTube 가 요청을 거절했습니다. status=403"));

        // when & then
        assertThatThrownBy(() -> resolver.resolve(WATCH_URL))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.YOUTUBE_API_ERROR));
    }

    // === given ===

    private YoutubeVideoListResponse videoResponse(Boolean embeddable, String privacyStatus, String liveBroadcastContent) {
        Map<String, Thumbnail> thumbnails = Map.of(
                "default", new Thumbnail(DEFAULT_THUMBNAIL_URL),
                "medium", new Thumbnail(MEDIUM_THUMBNAIL_URL)
        );
        Item item = new Item(
                new Snippet(TITLE, thumbnails, liveBroadcastContent),
                new ContentDetails(DURATION),
                new Status(embeddable, privacyStatus)
        );
        return new YoutubeVideoListResponse(List.of(item));
    }
}