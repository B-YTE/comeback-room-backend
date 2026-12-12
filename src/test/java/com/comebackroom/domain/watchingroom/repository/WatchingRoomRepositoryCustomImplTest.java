package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.tag.entity.Tag;
import com.comebackroom.domain.tag.repository.TagRepository;
import com.comebackroom.domain.watchingroom.dto.query.WatchingRoomSearchCondition;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import com.comebackroom.domain.watchingroom.enums.RoomSort;
import com.comebackroom.domain.watchingroom.enums.RoomStatusFilter;
import com.comebackroom.domain.watchingroom.enums.RoomVisibilityFilter;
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
public class WatchingRoomRepositoryCustomImplTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 21, 0);

    // 방의 종료 시각은 시작 시각 + 영상 길이(1시간)
    private static final int VIDEO_DURATION_SECONDS = 3600;

    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProfileRepository profileRepository;
    @Autowired
    private TagRepository tagRepository;
    @Autowired
    private WatchingRoomTagRepository watchingRoomTagRepository;

    private Member host;

    @BeforeEach
    void setUp() {
        host = memberRepository.save(
                Member.createLocalMember("userA", "encoded-password", "userA@test.com"));
    }

    @Nested
    @DisplayName("입장 가능한 방 조회")
    class FindJoinableRoomIds {

        @Test
        @DisplayName("입장이 열린 시각부터 종료 직전까지의 방만 조회한다")
        void roomsAroundBoundaries_returnsOnlyJoinableRooms() {
            // given
            givenRoom(NOW.minusHours(1)); // 종료 시각이 정확히 지금인 방
            WatchingRoom endsOneSecondLater = givenRoom(NOW.minusHours(1).plusSeconds(1));
            WatchingRoom opensExactlyNow = givenRoom(NOW.plusMinutes(30));
            givenRoom(NOW.plusMinutes(30).plusSeconds(1));
            givenRoom(NOW.plusDays(10));

            // when
            List<Long> roomIds = watchingRoomRepository.findJoinableRoomIds(NOW);

            // then
            assertThat(roomIds)
                    .containsExactlyInAnyOrder(endsOneSecondLater.getId(), opensExactlyNow.getId());
        }
    }

    @Nested
    @DisplayName("시청방 목록 조회")
    class SearchRooms {

        @Test
        @DisplayName("종료된 방은 제외하고, 시작 시각 정각부터 LIVE로 보며, 먼 미래의 예정 방도 SCHEDULED로 조회한다")
        void statusFilter_excludesEndedAndSplitsLiveAndScheduledAtStartAt() {
            // given
            givenRoom(NOW.minusHours(1)); // 종료 시각이 정확히 지금인 방
            WatchingRoom startsExactlyNow = givenRoom(NOW);
            WatchingRoom startsOneSecondLater = givenRoom(NOW.plusSeconds(1));
            WatchingRoom farFuture = givenRoom(NOW.plusDays(20));

            // when
            Page<WatchingRoom> allRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, null, null),
                    RoomSort.LATEST, PageRequest.of(0, 10));
            Page<WatchingRoom> liveRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.LIVE, RoomVisibilityFilter.ALL, null, null),
                    RoomSort.LATEST, PageRequest.of(0, 10));
            Page<WatchingRoom> scheduledRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.SCHEDULED, RoomVisibilityFilter.ALL, null, null),
                    RoomSort.LATEST, PageRequest.of(0, 10));

            // then
            assertThat(allRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactlyInAnyOrder(
                            startsExactlyNow.getId(), startsOneSecondLater.getId(), farFuture.getId());
            assertThat(liveRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(startsExactlyNow.getId());
            assertThat(scheduledRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactlyInAnyOrder(startsOneSecondLater.getId(), farFuture.getId());
        }

        @Test
        @DisplayName("공개 범위 필터는 공개방과 비공개방을 나눠서 조회한다")
        void visibilityFilter_splitsPublicAndPrivateRooms() {
            // given
            WatchingRoom publicRoom = givenRoom(NOW.plusHours(1));
            WatchingRoom privateRoom = watchingRoomRepository.save(
                    givenRoomBuilder(NOW.plusHours(2)).isPublic(false).privateCode("102030").build());

            // when
            Page<WatchingRoom> publicRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.PUBLIC, null, null),
                    RoomSort.LATEST, PageRequest.of(0, 10));
            Page<WatchingRoom> privateRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.PRIVATE, null, null),
                    RoomSort.LATEST, PageRequest.of(0, 10));

            // then
            assertThat(publicRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(publicRoom.getId());
            assertThat(privateRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(privateRoom.getId());
        }

        @Test
        @DisplayName("키워드는 방 제목, 영상 제목, 호스트 닉네임, 태그에서 대소문자를 구분하지 않고 부분 일치한다")
        void keyword_matchesTitleVideoTitleHostNicknameAndTag() {
            // given
            Member otherHost = memberRepository.save(
                    Member.createLocalMember("userB", "encoded-password", "userB@test.com"));
            profileRepository.save(Profile.builder().member(host).nickname("뉴진스덕후").build());
            profileRepository.save(Profile.builder().member(otherHost).nickname("IVE팬").build());
            Tag ive = tagRepository.save(Tag.builder().name("IVE").build());

            WatchingRoom byTitle = watchingRoomRepository.save(
                    givenRoomBuilder(NOW.plusHours(1)).title("Ive 컴백 같이 보는 방").build());
            WatchingRoom byVideoTitle = watchingRoomRepository.save(
                    givenRoomBuilder(NOW.plusHours(2)).videoTitle("IVE 아이브 'ATTITUDE' 무대 교차편집").build());
            WatchingRoom byHostNickname = watchingRoomRepository.save(
                    givenRoomBuilder(NOW.plusHours(3)).host(otherHost).build());
            WatchingRoom byTag = givenRoom(NOW.plusHours(4));
            givenTags(byTag, ive);
            givenRoom(NOW.plusHours(5)); // 키워드와 맞는 곳이 없는 방

            // when
            Page<WatchingRoom> rooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, "ive", "IVE"),
                    RoomSort.LATEST, PageRequest.of(0, 10));

            // then
            assertThat(rooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactlyInAnyOrder(
                            byTitle.getId(), byVideoTitle.getId(), byHostNickname.getId(), byTag.getId());
        }

        @Test
        @DisplayName("태그는 공백을 빼고 대문자로 맞춰 검색하고, 맞는 태그가 여러 개여도 방은 한 번만 조회한다")
        void tagKeyword_isNormalizedAndRoomWithMultipleMatchingTagsAppearsOnce() {
            // given
            WatchingRoom room = givenRoom(NOW.plusHours(1));
            givenTags(room,
                    tagRepository.save(Tag.builder().name("AESPA").build()),
                    tagRepository.save(Tag.builder().name("AESPA팬").build()));

            // when
            Page<WatchingRoom> rooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, "ae spa", "AESPA"),
                    RoomSort.LATEST, PageRequest.of(0, 10));

            // then
            assertThat(rooms.getContent()).extracting(WatchingRoom::getId).containsExactly(room.getId());
            assertThat(rooms.getTotalElements()).isEqualTo(1);
        }

        @Test
        @DisplayName("키워드의 %와 _는 와일드카드가 아니라 일반 문자로 검색한다")
        void keywordWildcardCharacters_areSearchedAsLiterals() {
            // given
            WatchingRoom percent = watchingRoomRepository.save(
                    givenRoomBuilder(NOW.plusHours(1)).title("에스파 100% 응원").build());
            watchingRoomRepository.save(givenRoomBuilder(NOW.plusHours(2)).title("에스파 1000 응원").build());
            WatchingRoom underscore = watchingRoomRepository.save(
                    givenRoomBuilder(NOW.plusHours(3)).title("ae_spa 응원").build());
            watchingRoomRepository.save(givenRoomBuilder(NOW.plusHours(4)).title("aexspa 응원").build());

            // when
            Page<WatchingRoom> percentRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, "100%", "100%"),
                    RoomSort.LATEST, PageRequest.of(0, 10));
            Page<WatchingRoom> underscoreRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, "ae_spa", "AE_SPA"),
                    RoomSort.LATEST, PageRequest.of(0, 10));

            // then
            assertThat(percentRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(percent.getId());
            assertThat(underscoreRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(underscore.getId());
        }

        @Test
        @DisplayName("START 정렬은 LIVE는 시작한 지 얼마 안 된 방부터, SCHEDULED는 시작이 임박한 방부터 조회한다")
        void startSort_ordersLiveByLatestStartAndScheduledByNearestStart() {
            // given
            WatchingRoom later = givenRoom(NOW.plusHours(2));
            WatchingRoom liveOld = givenRoom(NOW.minusMinutes(50));
            WatchingRoom soon = givenRoom(NOW.plusMinutes(10));
            WatchingRoom liveRecent = givenRoom(NOW.minusMinutes(10));

            // when
            Page<WatchingRoom> liveRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.LIVE, RoomVisibilityFilter.ALL, null, null),
                    RoomSort.START, PageRequest.of(0, 10));
            Page<WatchingRoom> scheduledRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.SCHEDULED, RoomVisibilityFilter.ALL, null, null),
                    RoomSort.START, PageRequest.of(0, 10));
            Page<WatchingRoom> allRooms = watchingRoomRepository.searchRooms(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, null, null),
                    RoomSort.START, PageRequest.of(0, 10));

            // then
            assertThat(liveRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(liveRecent.getId(), liveOld.getId());
            assertThat(scheduledRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(soon.getId(), later.getId());
            assertThat(allRooms.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(liveRecent.getId(), liveOld.getId(), soon.getId(), later.getId());
        }

        @Test
        @DisplayName("LATEST 정렬은 최근 생성순이고, 페이지는 요청한 크기로 나뉘며 범위를 넘으면 빈 목록이다")
        void pages_areOrderedByLatestSplitBySizeAndOutOfRangePageIsEmpty() {
            // given
            WatchingRoom first = givenRoom(NOW.plusHours(1));
            WatchingRoom second = givenRoom(NOW.plusHours(2));
            WatchingRoom third = givenRoom(NOW.plusHours(3));
            WatchingRoom fourth = givenRoom(NOW.plusHours(4));
            WatchingRoom fifth = givenRoom(NOW.plusHours(5));
            WatchingRoomSearchCondition condition =
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, null, null);

            // when
            Page<WatchingRoom> firstPage = watchingRoomRepository
                    .searchRooms(condition, RoomSort.LATEST, PageRequest.of(0, 2));
            Page<WatchingRoom> secondPage = watchingRoomRepository
                    .searchRooms(condition, RoomSort.LATEST, PageRequest.of(1, 2));
            Page<WatchingRoom> lastPage = watchingRoomRepository
                    .searchRooms(condition, RoomSort.LATEST, PageRequest.of(2, 2));
            Page<WatchingRoom> outOfRangePage = watchingRoomRepository
                    .searchRooms(condition, RoomSort.LATEST, PageRequest.of(5, 2));

            // then
            assertThat(firstPage.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(fifth.getId(), fourth.getId());
            assertThat(secondPage.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(third.getId(), second.getId());
            assertThat(lastPage.getContent()).extracting(WatchingRoom::getId)
                    .containsExactly(first.getId());
            assertThat(firstPage.getTotalElements()).isEqualTo(5);
            assertThat(firstPage.hasNext()).isTrue();
            assertThat(lastPage.hasNext()).isFalse();
            assertThat(outOfRangePage.getContent()).isEmpty();
            assertThat(outOfRangePage.getTotalElements()).isEqualTo(5);
        }
    }

    @Nested
    @DisplayName("인원순 정렬용 후보 조회")
    class FindFilteredRoomIds {

        @Test
        @DisplayName("종료되지 않은 방의 id만 최근 생성순으로 조회한다")
        void notEndedRooms_areOrderedByCreatedAtDesc() {
            // given
            WatchingRoom first = givenRoom(NOW.plusHours(1));
            WatchingRoom second = givenRoom(NOW.plusHours(2));
            WatchingRoom third = givenRoom(NOW.plusHours(3));
            givenRoom(NOW.minusHours(1)); // 종료 시각이 정확히 지금인 방

            // when
            List<Long> roomIds = watchingRoomRepository.findFilteredRoomIds(
                    givenCondition(RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, null, null));

            // then
            assertThat(roomIds).containsExactly(third.getId(), second.getId(), first.getId());
        }
    }

    // === given ===
    private WatchingRoom givenRoom(LocalDateTime startAt) {
        return watchingRoomRepository.save(givenRoomBuilder(startAt).build());
    }

    private WatchingRoom.WatchingRoomBuilder givenRoomBuilder(LocalDateTime startAt) {
        return WatchingRoom.builder()
                .host(host)
                .title("NewJeans 'Supernatural' 같이 보는 방")
                .videoUrl("https://youtube.com/watch?v=newjeans-supernatural")
                .videoTitle("NewJeans 뉴진스 'Supernatural' 무대 교차편집")
                .videoThumbnailUrl("https://img.youtube.com/vi/newjeans-supernatural/hqdefault.jpg")
                .videoDurationSeconds(VIDEO_DURATION_SECONDS)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt);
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

    private WatchingRoomSearchCondition givenCondition(
            RoomStatusFilter status, RoomVisibilityFilter visibility, String keyword, String normalizedKeyword
    ) {
        return new WatchingRoomSearchCondition(NOW, status, visibility, keyword, normalizedKeyword);
    }
}