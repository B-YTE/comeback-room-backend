package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class WatchingRoomDetailResponseTest {

    private static final LocalDateTime START_AT = LocalDateTime.of(2026, 11, 26, 21, 0);
    private static final LocalDateTime ENTERABLE_AT = LocalDateTime.of(2026, 11, 26, 20, 30);
    private static final Long HOST_ID = 12L;
    private static final Long OTHER_MEMBER_ID = 45L;
    private static final String PRIVATE_CODE = "102030";
    private static final int CURRENT_PARTICIPANTS = 342;
    private static final int TOTAL_PARTICIPANTS = 9810;

    private final Member host = memberWithId(HOST_ID);
    private final Profile hostProfile = Profile.builder()
            .member(host)
            .nickname("nickname")
            .build();
    private final WatchingRoom room = WatchingRoom.builder()
            .host(host)
            .title("title")
            .videoUrl("url")
            .videoTitle("video")
            .videoThumbnailUrl("thumbnail")
            .videoDurationSeconds(3600)
            .maxParticipants(10)
            .isPublic(false)
            .privateCode(PRIVATE_CODE)
            .startAt(START_AT)
            .build();

    @Test
    @DisplayName("방송 시작 전에는 입장 가능 시각과 현재 참여자 수를 반환한다")
    void ofScheduledRoom_hasEnterableAtWithoutPosition() {
        // given
        LocalDateTime now = ENTERABLE_AT.plusMinutes(10);

        // when
        WatchingRoomDetailResponse response = WatchingRoomDetailResponse.of(
                now, room, hostProfile, OTHER_MEMBER_ID, CURRENT_PARTICIPANTS, null, List.of());

        // then
        assertThat(response.status()).isEqualTo(RoomStatus.SCHEDULED);
        assertThat(response.joinable()).isTrue();
        assertThat(response.enterableAt()).isEqualTo(ENTERABLE_AT);
        assertThat(response.currentPositionSeconds()).isNull();
        assertThat(response.currentParticipants()).isEqualTo(CURRENT_PARTICIPANTS);
        assertThat(response.totalParticipants()).isNull();
    }

    @Test
    @DisplayName("방송 중에는 재생 위치와 현재 참여자 수를 반환한다")
    void ofLiveRoom_hasPositionAndCurrentParticipants() {
        // given
        LocalDateTime now = START_AT.plusMinutes(10);

        // when
        WatchingRoomDetailResponse response = WatchingRoomDetailResponse.of(
                now, room, hostProfile, OTHER_MEMBER_ID, CURRENT_PARTICIPANTS, null, List.of());

        // then
        assertThat(response.status()).isEqualTo(RoomStatus.LIVE);
        assertThat(response.joinable()).isTrue();
        assertThat(response.currentPositionSeconds()).isEqualTo(600);
        assertThat(response.currentParticipants()).isEqualTo(CURRENT_PARTICIPANTS);
        assertThat(response.totalParticipants()).isNull();
    }

    @Test
    @DisplayName("방송 종료 후에는 전체 참여자 수만 반환한다")
    void ofEndedRoom_hasOnlyTotalParticipants() {
        // given
        LocalDateTime now = START_AT.plusHours(1);

        // when
        WatchingRoomDetailResponse response = WatchingRoomDetailResponse.of(
                now, room, hostProfile, OTHER_MEMBER_ID, null, TOTAL_PARTICIPANTS, List.of());

        // then
        assertThat(response.status()).isEqualTo(RoomStatus.ENDED);
        assertThat(response.joinable()).isFalse();
        assertThat(response.enterableAt()).isNull();
        assertThat(response.currentPositionSeconds()).isNull();
        assertThat(response.currentParticipants()).isNull();
        assertThat(response.totalParticipants()).isEqualTo(TOTAL_PARTICIPANTS);
    }

    @Test
    @DisplayName("비공개 코드는 방장에게만 반환한다")
    void privateCode_isOnlyForHost() {
        // given
        LocalDateTime now = START_AT.plusMinutes(10);

        // when
        WatchingRoomDetailResponse forHost = WatchingRoomDetailResponse.of(
                now, room, hostProfile, HOST_ID, CURRENT_PARTICIPANTS, null, List.of());
        WatchingRoomDetailResponse forOtherMember = WatchingRoomDetailResponse.of(
                now, room, hostProfile, OTHER_MEMBER_ID, CURRENT_PARTICIPANTS, null, List.of());

        // then
        assertThat(forHost.isHost()).isTrue();
        assertThat(forHost.privateCode()).isEqualTo(PRIVATE_CODE);
        assertThat(forOtherMember.isHost()).isFalse();
        assertThat(forOtherMember.privateCode()).isNull();
    }

    // === given ===

    private static Member memberWithId(Long id) {
        Member member = Member.createLocalMember("userA", "encoded", "userA@test.com");
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }
}