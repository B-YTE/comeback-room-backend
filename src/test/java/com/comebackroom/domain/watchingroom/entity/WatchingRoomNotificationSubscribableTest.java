package com.comebackroom.domain.watchingroom.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

public class WatchingRoomNotificationSubscribableTest {

    private static final LocalDateTime START_AT = LocalDateTime.of(2026, 12, 1, 21, 0);

    private final WatchingRoom room = WatchingRoom.builder()
            .title("title")
            .videoUrl("url")
            .videoTitle("video")
            .videoThumbnailUrl("thumbnail")
            .videoDurationSeconds(3600)
            .maxParticipants(10)
            .isPublic(true)
            .startAt(START_AT)
            .build();

    @ParameterizedTest(name = "{0} -> 신청 가능 {1}")
    @CsvSource({
            "2026-12-01T20:29:59, true",
            "2026-12-01T20:30:00, false",
            "2026-12-01T21:10:00, false"
    })
    @DisplayName("알림 신청은 입장 가능 시각(시작 30분 전) 전까지만 가능하다")
    void isNotificationSubscribable_boundaries(LocalDateTime now, boolean expected) {
        assertThat(room.isNotificationSubscribable(now)).isEqualTo(expected);
    }
}
