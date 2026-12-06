package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.global.config.JpaConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@Import({TestcontainersConfiguration.class, JpaConfig.class})
public class WatchingRoomRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 21, 0);

    private static final LocalDateTime EXISTING_START = LocalDateTime.of(2026, 12, 2, 22, 0);
    private static final LocalDateTime EXISTING_END = EXISTING_START.plusHours(1);

    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private MemberRepository memberRepository;

    private Member host;
    private Member otherHost;

    @BeforeEach
    void setUp() {
        host = memberRepository.save(
                Member.createLocalMember("userA", "encoded-password", "userA@test.com"));
        otherHost = memberRepository.save(
                Member.createLocalMember("userB", "encoded-password", "userB@test.com"));
    }

    @Nested
    @DisplayName("종료되지 않은 방 조회")
    class CountNotEndedByHost {

        @Test
        @DisplayName("종료된 방과 다른 호스트의 방은 제외한다")
        void mixedRooms_countsOnlyMyRoomsNotEnded() {
            // given
            givenRoom(host, NOW.minusHours(1));
            givenEndedRoom(host, NOW.plusDays(1));
            givenRoom(otherHost, NOW.plusDays(1));
            givenRoom(host, NOW.plusDays(2));
            givenRoom(host, NOW.minusHours(1).plusSeconds(1));

            // when
            long count = watchingRoomRepository.countNotEndedByHost(host.getId(), NOW);

            // then
            assertThat(count).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("방 시간 중복 확인")
    class ExistsOverlappingByHost {

        @Test
        @DisplayName("기존 방이 끝나는 시각에 시작하면 중복되지 않는다")
        void newRoomStartingWhenExistingEnds_isNotOverlapping() {
            // given
            givenRoom(host, EXISTING_START);

            // when
            boolean overlapping = watchingRoomRepository.existsOverlappingByHost(
                    host.getId(), EXISTING_END, EXISTING_END.plusHours(1));

            // then
            assertThat(overlapping).isFalse();
        }

        @Test
        @DisplayName("기존 방이 시작하는 시각에 끝나면 중복되지 않는다")
        void newRoomEndingWhenExistingStarts_isNotOverlapping() {
            // given
            givenRoom(host, EXISTING_START);

            // when
            boolean overlapping = watchingRoomRepository.existsOverlappingByHost(
                    host.getId(), EXISTING_START.minusHours(1), EXISTING_START);

            // then
            assertThat(overlapping).isFalse();
        }

        @Test
        @DisplayName("새 방의 시간이 기존 방의 시간에 포함되면 중복된다")
        void newRoomInsideExisting_isOverlapping() {
            // given
            givenRoom(host, EXISTING_START);

            // when
            boolean overlapping = watchingRoomRepository.existsOverlappingByHost(
                    host.getId(), EXISTING_START.plusMinutes(20), EXISTING_START.plusMinutes(40));

            // then
            assertThat(overlapping).isTrue();
        }

        @Test
        @DisplayName("종료된 방과 다른 호스트의 방은 중복 확인에서 제외한다")
        void endedAndOtherHostRooms_areIgnored() {
            // given
            givenEndedRoom(host, EXISTING_START);
            givenRoom(otherHost, EXISTING_START);

            // when
            boolean overlapping = watchingRoomRepository.existsOverlappingByHost(
                    host.getId(), EXISTING_START, EXISTING_END);

            // then
            assertThat(overlapping).isFalse();
        }
    }

    // === given ===

    private WatchingRoom givenRoom(Member host, LocalDateTime startAt) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("IVE 'ATTITUDE' 같이 보는 방")
                .videoUrl("https://youtube.com/watch?v=ive-attitude")
                .videoTitle("IVE 아이브 'ATTITUDE' 무대 교차편집")
                .videoThumbnailUrl("https://img.youtube.com/vi/ive-attitude/hqdefault.jpg")
                .videoDurationSeconds(3600)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build());
    }

    private void givenEndedRoom(Member host, LocalDateTime startAt) {
        WatchingRoom room = givenRoom(host, startAt);
        room.start();
        room.end();
    }
}