package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.tag.entity.Tag;
import com.comebackroom.domain.tag.repository.TagRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import com.comebackroom.global.config.JpaConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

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
    @Autowired
    private TagRepository tagRepository;
    @Autowired
    private WatchingRoomTagRepository watchingRoomTagRepository;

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
            givenRoom(host, NOW.minusDays(1));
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
            givenRoom(host, EXISTING_START.minusDays(1));
            givenRoom(otherHost, EXISTING_START);

            // when
            boolean overlapping = watchingRoomRepository.existsOverlappingByHost(
                    host.getId(), EXISTING_START, EXISTING_END);

            // then
            assertThat(overlapping).isFalse();
        }
    }

    @Nested
    @DisplayName("내가 만든 방 목록 조회")
    class FindMyRooms {

        @Test
        @DisplayName("다른 호스트의 방은 제외하고 시작 시각, 방 id가 큰 순서로 정렬한다")
        void mixedRooms_returnsOnlyMyRoomsOrderedByStartAtThenIdDesc() {
            // given
            WatchingRoom earliest = givenRoom(host, NOW.minusDays(1));
            WatchingRoom sameStartFirst = givenRoom(host, NOW);
            WatchingRoom sameStartSecond = givenRoom(host, NOW);
            givenRoom(otherHost, NOW.plusDays(1));

            // when
            Page<WatchingRoom> result = watchingRoomRepository
                    .findMyRooms(host.getId(), PageRequest.of(0, 10));

            // then
            assertThat(result.getContent())
                    .extracting(WatchingRoom::getId)
                    .containsExactly(
                            sameStartSecond.getId(), sameStartFirst.getId(), earliest.getId());
        }

        @Test
        @DisplayName("요청한 크기로 나누고, 범위를 벗어난 페이지는 빈 목록을 돌려준다")
        void pages_areSplitBySizeAndOutOfRangePageIsEmpty() {
            // given
            givenRoom(host, NOW.minusDays(2));
            givenRoom(host, NOW.minusDays(1));
            givenRoom(host, NOW);

            // when
            Page<WatchingRoom> firstPage = watchingRoomRepository
                    .findMyRooms(host.getId(), PageRequest.of(0, 2));
            Page<WatchingRoom> lastPage = watchingRoomRepository
                    .findMyRooms(host.getId(), PageRequest.of(1, 2));
            Page<WatchingRoom> outOfRangePage = watchingRoomRepository
                    .findMyRooms(host.getId(), PageRequest.of(5, 2));

            // then
            assertThat(firstPage.getContent()).hasSize(2);
            assertThat(firstPage.getTotalPages()).isEqualTo(2);
            assertThat(firstPage.hasNext()).isTrue();
            assertThat(lastPage.getContent()).hasSize(1);
            assertThat(lastPage.hasNext()).isFalse();
            assertThat(outOfRangePage.getContent()).isEmpty();
            assertThat(outOfRangePage.getTotalPages()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("태그를 모두 가진 내가 만든 방 조회")
    class FindMyRoomsWithAllTags {

        private Tag ive;
        private Tag comeback;
        private Tag newJeans;

        @BeforeEach
        void setUpTags() {
            ive = tagRepository.save(Tag.builder().name("IVE").build());
            comeback = tagRepository.save(Tag.builder().name("컴백").build());
            newJeans = tagRepository.save(Tag.builder().name("뉴진스").build());
        }

        @Test
        @DisplayName("요청한 태그를 모두 가진 내 방만 조회한다")
        void requestedTags_returnsOnlyMyRoomsHavingAllOfThem() {
            // given
            WatchingRoom bothTags = givenRoom(host, NOW.minusDays(2));
            WatchingRoom onlyIve = givenRoom(host, NOW.minusDays(1));
            WatchingRoom allThreeTags = givenRoom(host, NOW);
            WatchingRoom otherHostBothTags = givenRoom(otherHost, NOW);
            givenTags(bothTags, ive, comeback);
            givenTags(onlyIve, ive);
            givenTags(allThreeTags, ive, comeback, newJeans);
            givenTags(otherHostBothTags, ive, comeback);

            // when
            Page<WatchingRoom> result = watchingRoomRepository.findMyRoomsWithAllTags(
                    host.getId(), List.of("IVE", "컴백"), 2, PageRequest.of(0, 10));

            // then
            assertThat(result.getContent())
                    .extracting(WatchingRoom::getId)
                    .containsExactly(allThreeTags.getId(), bothTags.getId());
            assertThat(result.getTotalElements()).isEqualTo(2);
        }

        @Test
        @DisplayName("요청한 태그 중 없는 태그가 있으면 빈 목록을 돌려준다")
        void requestedTagNotExisting_returnsEmpty() {
            // given
            givenTags(givenRoom(host, NOW), ive, comeback);

            // when
            Page<WatchingRoom> result = watchingRoomRepository.findMyRoomsWithAllTags(
                    host.getId(), List.of("IVE", "에스파"), 2, PageRequest.of(0, 10));

            // then
            assertThat(result.getContent()).isEmpty();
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

    private void givenTags(WatchingRoom room, Tag... tags) {
        for (Tag tag : tags) {
            watchingRoomTagRepository.save(WatchingRoomTag.builder()
                    .room(room)
                    .tag(tag)
                    .displayName(tag.getName())
                    .build());
        }
    }
}