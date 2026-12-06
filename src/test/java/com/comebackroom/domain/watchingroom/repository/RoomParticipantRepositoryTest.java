package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.watchingroom.dto.query.RoomWithParticipantCount;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.global.config.JpaConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@Import({TestcontainersConfiguration.class, JpaConfig.class})
public class RoomParticipantRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 21, 0);
    private static final LocalDateTime SINCE = NOW.minusDays(7);

    private static final int VIDEO_DURATION_SECONDS = 3600;

    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private RoomParticipantRepository roomParticipantRepository;
    @Autowired
    private MemberRepository memberRepository;

    private Member host;
    private List<Member> fans;

    @BeforeEach
    void setUp() {
        host = givenMember("userA");
        fans = List.of(givenMember("userB"), givenMember("userC"), givenMember("userD"));
    }

    @Test
    @DisplayName("7일 이내에 종료된 공개방 중 참여자가 있는 방만 조회한다")
    void mixedRooms_returnsOnlyPublicRoomsEndedWithinPeriodWithParticipants() {
        // given
        WatchingRoom endedJustNow = givenRoom(NOW, true);
        WatchingRoom endedOneHourAgo = givenRoom(NOW.minusHours(1), true);
        WatchingRoom endedAtSince = givenRoom(SINCE, true);
        WatchingRoom notEndedYet = givenRoom(NOW.plusSeconds(1), true);
        WatchingRoom endedBeforeSince = givenRoom(SINCE.minusSeconds(1), true);
        WatchingRoom privateRoom = givenRoom(NOW.minusHours(1), false);
        givenRoom(NOW.minusHours(1), true); // 참여자가 없는 방

        for (WatchingRoom room : List.of(endedJustNow, endedOneHourAgo, endedAtSince,
                notEndedYet, endedBeforeSince, privateRoom)) {
            givenParticipants(room, 1);
        }

        // when
        List<RoomWithParticipantCount> result = roomParticipantRepository
                .findPopularRooms(NOW, SINCE, PageRequest.of(0, 10));

        // then
        assertThat(result)
                .extracting(popularRoom -> popularRoom.room().getId())
                .containsExactlyInAnyOrder(
                        endedJustNow.getId(), endedOneHourAgo.getId(), endedAtSince.getId());
    }

    @Test
    @DisplayName("참여자 수, 종료 시각, 방 id가 큰 순서로 정렬하고 요청한 개수만 조회한다")
    void rooms_areOrderedByParticipantsThenEndedAtThenIdAndLimited() {
        // given
        WatchingRoom threeEarlier = givenRoom(NOW.minusDays(3), true);
        WatchingRoom threeLater = givenRoom(NOW.minusDays(1), true);
        WatchingRoom twoFirst = givenRoom(NOW.minusDays(2), true);
        WatchingRoom twoSecond = givenRoom(NOW.minusDays(2), true); // twoFirst와 종료 시각이 같아 id가 큰 쪽이 앞
        WatchingRoom one = givenRoom(NOW.minusHours(1), true); // 종료는 가장 늦지만 참여자가 적어 마지막
        givenParticipants(threeEarlier, 3);
        givenParticipants(threeLater, 3);
        givenParticipants(twoFirst, 2);
        givenParticipants(twoSecond, 2);
        givenParticipants(one, 1);

        // when
        List<RoomWithParticipantCount> result = roomParticipantRepository
                .findPopularRooms(NOW, SINCE, PageRequest.of(0, 4));

        // then
        assertThat(result)
                .extracting(popularRoom -> popularRoom.room().getId(),
                        RoomWithParticipantCount::totalParticipants)
                .containsExactly(
                        tuple(threeLater.getId(), 3L),
                        tuple(threeEarlier.getId(), 3L),
                        tuple(twoSecond.getId(), 2L),
                        tuple(twoFirst.getId(), 2L));
    }

    // === given ===

    private Member givenMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "encoded-password", loginId + "@test.com"));
    }

    private WatchingRoom givenRoom(LocalDateTime endedAt, boolean isPublic) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("IVE 'ATTITUDE' 같이 보는 방")
                .videoUrl("https://youtube.com/watch?v=ive-attitude")
                .videoTitle("IVE 아이브 'ATTITUDE' 무대 교차편집")
                .videoThumbnailUrl("https://img.youtube.com/vi/ive-attitude/hqdefault.jpg")
                .videoDurationSeconds(VIDEO_DURATION_SECONDS)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030")
                .startAt(endedAt.minusSeconds(VIDEO_DURATION_SECONDS))
                .build());
    }

    private void givenParticipants(WatchingRoom room, int count) {
        for (Member fan : fans.subList(0, count)) {
            roomParticipantRepository.save(
                    RoomParticipant.builder().room(room).member(fan).build());
        }
    }
}