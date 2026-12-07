package com.comebackroom.domain.watchingroom.entity;

import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class WatchingRoomTest {

    private static final LocalDateTime START_AT = LocalDateTime.of(2026, 11, 26, 21, 0);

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


    @ParameterizedTest(name = "{0} → 입장 가능 {1}")
    @CsvSource({
            "2026-11-26T20:29:59, false",   // 시작 30분 전보다 1초 이름
            "2026-11-26T20:30:00, true",    // 시작 30분 전 정각 (포함)
            "2026-11-26T21:59:59, true",
            "2026-11-26T22:00:00, false"    // 종료 예정 정각 (미포함)
    })
    @DisplayName("입장은 시작 30분 전부터 종료 예정 시각 전까지 가능하다")
    void isJoinable_boundaries(LocalDateTime now, boolean expected) {
        assertThat(room.isJoinableAt(now)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → 방송 중 {1}")
    @CsvSource({
            "2026-11-26T20:59:59, false",
            "2026-11-26T21:00:00, true",    // 시작 정각 (포함)
            "2026-11-26T21:59:59, true",
            "2026-11-26T22:00:00, false"    // 종료 예정 정각 (미포함)
    })
    @DisplayName("방송 중은 시작 시각부터 종료 예정 시각 전까지다")
    void isLiveAt_boundaries(LocalDateTime now, boolean expected) {
        assertThat(room.isLiveAt(now)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "2026-11-26T20:59:59, SCHEDULED",
            "2026-11-26T21:00:00, LIVE",        // 시작 정각 (포함)
            "2026-11-26T21:59:59, LIVE",
            "2026-11-26T22:00:00, ENDED"        // 종료 예정 정각 (미포함)
    })
    @DisplayName("시작 시각부터 방송 중으로, 종료 시각부터 종료된 것으로 판단한다")
    void statusAt_boundaries(LocalDateTime now, RoomStatus expected) {
        assertThat(room.statusAt(now)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → 재생 위치 {1}초")
    @CsvSource({
            "2026-11-26T21:00:00, 0",           // 시작 정각
            "2026-11-26T21:10:00, 600",
            "2026-11-26T21:59:59, 3599"         // 종료 예정 1초 전
    })
    @DisplayName("방송 중인 경우 시작 시각으로부터 경과한 시간을 재생 위치로 반환한다")
    void currentPositionSecondsAt_whileLive(LocalDateTime now, int expected) {
        assertThat(room.currentPositionSecondsAt(now)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → 계산 불가")
    @CsvSource({
            "2026-11-26T20:59:59",              // 시작 1초 전
            "2026-11-26T22:00:00"               // 종료 예정 정각 (미포함)
    })
    @DisplayName("방송 중이 아닌 경우 재생 위치를 조회할 수 없다")
    void currentPositionSecondsAt_whenNotLive_throws(LocalDateTime now) {
        assertThatThrownBy(() -> room.currentPositionSecondsAt(now))
                .isInstanceOf(IllegalStateException.class);
    }
}