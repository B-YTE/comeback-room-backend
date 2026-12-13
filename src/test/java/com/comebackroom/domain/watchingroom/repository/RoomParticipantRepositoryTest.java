package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.tag.entity.Tag;
import com.comebackroom.domain.tag.repository.TagRepository;
import com.comebackroom.domain.watchingroom.dto.query.RoomWithParticipantCount;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import com.comebackroom.global.config.JpaConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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
    @Autowired
    private TagRepository tagRepository;
    @Autowired
    private WatchingRoomTagRepository watchingRoomTagRepository;

    private Member host;
    private List<Member> fans;
    private Tag ive;
    private Tag comeback;

    @BeforeEach
    void setUp() {
        host = givenMember("userA");
        fans = List.of(givenMember("userB"), givenMember("userC"), givenMember("userD"));
        ive = tagRepository.save(Tag.builder().name("IVE").build());
        comeback = tagRepository.save(Tag.builder().name("컴백").build());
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

    @Test
    @DisplayName("내가 참여한 방만 시작 시각, 방 id가 큰 순서로 정렬해 조회한다")
    void participatedRooms_returnsOnlyMyRoomsOrderedByStartAtThenIdDesc() {
        // given
        Member fan = fans.get(0);
        Member otherFan = fans.get(1);
        WatchingRoom earliest = givenRoom(NOW.minusDays(1), true);
        WatchingRoom sameStartFirst = givenRoom(NOW, true);
        WatchingRoom sameStartSecond = givenRoom(NOW, false);
        WatchingRoom notParticipated = givenRoom(NOW.plusDays(1), true);
        givenParticipation(fan, earliest, sameStartFirst, sameStartSecond);
        givenParticipation(otherFan, sameStartFirst, notParticipated);

        // when
        Page<WatchingRoom> result = roomParticipantRepository
                .findMyHistories(fan.getId(), PageRequest.of(0, 10));

        // then
        assertThat(result.getContent())
                .extracting(WatchingRoom::getId)
                .containsExactly(
                        sameStartSecond.getId(), sameStartFirst.getId(), earliest.getId());
        assertThat(result.getTotalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("요청한 태그를 모두 가진 방 중 내가 참여한 방만 조회한다")
    void requestedTags_returnsOnlyParticipatedRoomsHavingAllOfThem() {
        // given
        Member fan = fans.get(0);
        WatchingRoom bothTags = givenRoom(NOW.minusDays(1), true);
        WatchingRoom onlyIve = givenRoom(NOW.minusHours(1), true);
        WatchingRoom bothTagsNotParticipated = givenRoom(NOW, true);
        givenTags(bothTags, ive, comeback);
        givenTags(onlyIve, ive);
        givenTags(bothTagsNotParticipated, ive, comeback);
        givenParticipation(fan, bothTags, onlyIve);

        // when
        Page<WatchingRoom> result = roomParticipantRepository.findMyHistoriesWithAllTags(
                fan.getId(), List.of("IVE", "컴백"), 2, PageRequest.of(0, 10));

        // then
        assertThat(result.getContent())
                .extracting(WatchingRoom::getId)
                .containsExactly(bothTags.getId());
        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("요청한 태그 중 없는 태그가 있으면 빈 목록을 돌려준다")
    void requestedTagNotExisting_returnsEmpty() {
        // given
        Member fan = fans.get(0);
        WatchingRoom room = givenRoom(NOW, true);
        givenTags(room, ive, comeback);
        givenParticipation(fan, room);

        // when
        Page<WatchingRoom> result = roomParticipantRepository.findMyHistoriesWithAllTags(
                fan.getId(), List.of("IVE", "에스파"), 2, PageRequest.of(0, 10));

        // then
        assertThat(result.getContent()).isEmpty();
    }
    @Test
    @DisplayName("시작 시점 기록 일괄 저장은 회원들을 모두 저장하고 저장한 수를 돌려준다")
    void insertIgnoringExisting_savesAllMembers() {
        // given
        WatchingRoom room = givenRoom(NOW.plusHours(1), true);
        Set<Long> memberIds = fans.stream().map(Member::getId).collect(Collectors.toSet());

        // when
        int inserted = roomParticipantRepository.insertIgnoringExisting(room.getId(), memberIds, NOW);

        // then
        assertThat(inserted).isEqualTo(fans.size());
        assertThat(roomParticipantRepository.countByRoomId(room.getId())).isEqualTo(fans.size());
    }

    @Test
    @DisplayName("이미 기록된 회원은 건너뛰고 새로 저장한 수만 돌려준다")
    void insertIgnoringExisting_skipsAlreadyRecordedMember() {
        // given
        WatchingRoom room = givenRoom(NOW.plusHours(1), true);
        Member alreadyRecorded = fans.get(0);
        Member newMember = fans.get(1);
        givenParticipation(alreadyRecorded, room);

        // when
        int inserted = roomParticipantRepository.insertIgnoringExisting(
                room.getId(), Set.of(alreadyRecorded.getId(), newMember.getId()), NOW);

        // then
        assertThat(inserted).isEqualTo(1);
        assertThat(roomParticipantRepository.countByRoomId(room.getId())).isEqualTo(2L);
    }

    @Test
    @DisplayName("같은 회원들로 두 번 저장해도 예외 없이 두 번째는 아무것도 저장하지 않는다")
    void insertIgnoringExisting_isIdempotent() {
        // given
        WatchingRoom room = givenRoom(NOW.plusHours(1), true);
        Set<Long> memberIds = fans.stream().map(Member::getId).collect(Collectors.toSet());
        roomParticipantRepository.insertIgnoringExisting(room.getId(), memberIds, NOW);

        // when
        int insertedAgain = roomParticipantRepository.insertIgnoringExisting(room.getId(), memberIds, NOW);

        // then
        assertThat(insertedAgain).isZero();
        assertThat(roomParticipantRepository.countByRoomId(room.getId())).isEqualTo(fans.size());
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

    private void givenParticipation(Member member, WatchingRoom... rooms) {
        for (WatchingRoom room : rooms) {
            roomParticipantRepository.save(
                    RoomParticipant.builder().room(room).member(member).build());
        }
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