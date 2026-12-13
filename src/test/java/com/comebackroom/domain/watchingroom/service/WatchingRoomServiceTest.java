package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.poll.service.PollService;
import com.comebackroom.domain.tag.dto.NormalizedTag;
import com.comebackroom.domain.tag.service.TagNormalizer;
import com.comebackroom.domain.watchingroom.dto.query.WatchingRoomSearchCondition;
import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.WatchingRoomListRequest;
import com.comebackroom.domain.watchingroom.dto.response.CreateWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.JoinWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomDetailResponse;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomSort;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.enums.RoomStatusFilter;
import com.comebackroom.domain.watchingroom.enums.RoomVisibilityFilter;
import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.youtube.VideoInfo;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoResolver;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.websocket.ticket.WebSocketTicketStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomListResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomListResponse.WatchingRoomResponse;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
public class WatchingRoomServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 1, 21, 0);
    private static final Long ROOM_ID = 1L;
    private static final String ROOM_TITLE = "아이브 팬미팅";
    private static final Long MEMBER_ID = 10L;
    private static final String TAB_ID = "tab-1";
    private static final String TICKET = "ticket-1";
    private static final int MAX_PARTICIPANTS = 5;
    private static final String NICKNAME = "다이브";
    private static final Long HOST_ID = 20L;

    @Mock private RoomPresenceStore presenceStore;
    @Mock private WebSocketTicketStore ticketStore;
    @Mock private WatchingRoomTagService watchingRoomTagService;
    @Mock private WatchingRoomCreator roomCreator;
    @Mock private YoutubeVideoResolver videoResolver;
    @Mock private PollService pollService;
    @Mock private TagNormalizer tagNormalizer;
    @Mock private ApplicationEventPublisher eventPublisher;

    @Mock private WatchingRoomRepository watchingRoomRepository;
    @Mock private RoomParticipantRepository roomParticipantRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private ProfileRepository profileRepository;


    @Mock private WatchingRoom room;
    @Mock private Member member;
    @Mock private Profile profile;
    @Mock private VideoInfo video;

    private WatchingRoomService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(KST).toInstant(), KST);
        service = new WatchingRoomService(
                clock, presenceStore, ticketStore, watchingRoomTagService,
                roomCreator, videoResolver, pollService, tagNormalizer,
                watchingRoomRepository, roomParticipantRepository,
                memberRepository, profileRepository, eventPublisher
        );
    }

    @Nested
    @DisplayName("시청방 참가")
    class JoinRoom {

        @Test
        @DisplayName("비공개방에서 틀린 코드를 보내면 거부하고, 자리는 예약하지 않는다")
        void joinWithWrongCode_isRejectedWithoutReserving() {
            // given
            givenJoinableRoom(false);
            given(room.getPrivateCode()).willReturn("123456");

            // when & then
            assertThatThrownBy(() -> service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest("000000")))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.INVALID_PRIVATE_CODE));
            then(presenceStore).should(never()).reserve(any(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("비공개방이어도 방장은 코드 없이 참가한다")
        void hostJoinsPrivateRoomWithoutCode() {
            // given
            givenJoinableRoom(false);
            given(room.isHost(MEMBER_ID)).willReturn(true);
            givenReserve(true);
            givenTicketIssued();

            // when
            JoinWatchingRoomResponse response =
                    service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null));

            // then
            assertThat(response.ticket()).isEqualTo(TICKET);
        }

        @Test
        @DisplayName("비공개방이어도 이미 접속 중인 회원은 코드 없이 참가한다")
        void connectedMemberJoinsPrivateRoomWithoutCode() {
            // given
            givenJoinableRoom(false);
            given(room.getId()).willReturn(ROOM_ID);
            given(presenceStore.isConnected(ROOM_ID, MEMBER_ID)).willReturn(true);
            givenReserve(true);
            givenTicketIssued();

            // when
            JoinWatchingRoomResponse response =
                    service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null));

            // then
            assertThat(response.ticket()).isEqualTo(TICKET);
        }

        @Test
        @DisplayName("비공개방이어도 시청 기록이 있는 회원은 코드 없이 참가한다")
        void memberWithRecordJoinsPrivateRoomWithoutCode() {
            // given
            givenJoinableRoom(false);
            given(room.getId()).willReturn(ROOM_ID);
            given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(true);
            givenReserve(true);
            givenTicketIssued();

            // when
            JoinWatchingRoomResponse response =
                    service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null));

            // then
            assertThat(response.ticket()).isEqualTo(TICKET);
        }

        @Test
        @DisplayName("정원이 가득 차면 거부하고 ticket을 발급하지 않는다")
        void joinWhenFull_isRejectedWithoutTicket() {
            // given
            givenJoinableRoom(true);
            givenReserve(false);

            // when & then
            assertThatThrownBy(() -> service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null)))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_FULL));
            then(ticketStore).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방송 중에 참가하면 시청 기록을 저장한다")
        void joinWhileLive_recordsParticipation() {
            // given
            givenJoinableRoom(true);
            givenReserve(true);
            givenTicketIssued();
            givenLiveRoom();

            // when
            JoinWatchingRoomResponse response =
                    service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null));

            // then
            then(roomParticipantRepository).should().save(any(RoomParticipant.class));
            assertThat(response.status()).isEqualTo(RoomStatus.LIVE);
        }

        @Test
        @DisplayName("대기화면 단계에서 참가하면 시청 기록을 저장하지 않는다")
        void joinBeforeStart_doesNotRecordParticipation() {
            // given
            givenJoinableRoom(true);
            givenReserve(true);
            givenTicketIssued();

            // when
            JoinWatchingRoomResponse response =
                    service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null));

            // then
            then(roomParticipantRepository).should(never()).save(any());
            assertThat(response.status()).isEqualTo(RoomStatus.SCHEDULED);
        }

        @Test
        @DisplayName("시청 기록이 동시에 저장되어 충돌해도 정상으로 처리한다")
        void joinWhenRecordSavedConcurrently_succeeds() {
            // given
            givenJoinableRoom(true);
            givenReserve(true);
            givenTicketIssued();
            givenLiveRoom();
            given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID))
                    .willReturn(false, true);
            given(roomParticipantRepository.save(any(RoomParticipant.class)))
                    .willThrow(new DataIntegrityViolationException("duplicate"));

            // when & then
            assertThatCode(() -> service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("중복이 아닌 무결성 오류는 삼키지 않고 다시 던진다")
        void joinWhenRecordFailsForOtherReason_propagates() {
            // given
            givenJoinableRoom(true);
            givenReserve(true);
            givenTicketIssued();
            givenLiveRoom();
            given(roomParticipantRepository.save(any(RoomParticipant.class)))
                    .willThrow(new DataIntegrityViolationException("fk violation"));

            // when & then
            assertThatThrownBy(() -> service.joinRoom(ROOM_ID, MEMBER_ID, new JoinWatchingRoomRequest(null)))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        // === given ===

        private void givenJoinableRoom(boolean isPublic) {
            given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room));
            given(room.isJoinableAt(NOW)).willReturn(true);
            given(room.getIsPublic()).willReturn(isPublic);
        }

        private void givenReserve(boolean reserved) {
            given(room.getMaxParticipants()).willReturn(MAX_PARTICIPANTS);
            given(presenceStore.reserve(ROOM_ID, MEMBER_ID, MAX_PARTICIPANTS, WebSocketTicketStore.TTL))
                    .willReturn(reserved);
        }

        private void givenTicketIssued() {
            given(ticketStore.issue(eq(MEMBER_ID), eq(ROOM_ID), anyString())).willReturn(TICKET);
        }

        private void givenLiveRoom() {
            given(room.isLiveAt(NOW)).willReturn(true);
            given(room.getId()).willReturn(ROOM_ID);
            given(memberRepository.getReferenceById(MEMBER_ID)).willReturn(member);
        }
    }

    @Nested
    @DisplayName("시청방 나가기")
    class LeaveRoom {

        @Test
        @DisplayName("없는 방에서 나가면 404 예외이고, 접속 상태는 건드리지 않는다")
        void leaveUnknownRoom_isRejected() {
            // given
            given(watchingRoomRepository.existsById(ROOM_ID)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> service.leaveRoom(ROOM_ID, MEMBER_ID, TAB_ID))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
            then(presenceStore).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("Redis 장애로 접속 상태 정리에 실패해도 나가기는 성공으로 처리한다")
        void leaveWhenStoreFails_stillSucceeds() {
            // given
            given(watchingRoomRepository.existsById(ROOM_ID)).willReturn(true);
            given(presenceStore.disconnect(ROOM_ID, MEMBER_ID, TAB_ID))
                    .willThrow(new IllegalStateException("redis down"));

            // when & then
            assertThatCode(() -> service.leaveRoom(ROOM_ID, MEMBER_ID, TAB_ID))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("시청방 생성")
    class CreateRoom {

        @ParameterizedTest(name = "{0} → 거부")
        @CsvSource({
                "2026-11-01T21:04:59",
                "2026-12-01T21:00:01"
        })
        @DisplayName("시작 시각이 허용 범위(5분 뒤 ~ 30일 뒤) 밖이면 거부하고, 영상은 조회하지 않는다")
        void createWithStartAtOutOfRange_isRejectedWithoutResolvingVideo(LocalDateTime startAt) {
            // when & then
            assertThatThrownBy(() -> service.createRoom(MEMBER_ID, givenRequest(startAt)))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.INVALID_START_TIME));
            then(videoResolver).shouldHaveNoInteractions();
        }

        @ParameterizedTest(name = "{0} → 생성")
        @CsvSource({
                "2026-11-01T21:05:00",
                "2026-12-01T21:00:00"
        })
        @DisplayName("시작 시각이 허용 범위의 끝(5분 뒤, 30일 뒤)이면 방을 생성하고 응답한다")
        void createWithStartAtAtLimit_createsRoom(LocalDateTime startAt) {
            // given
            CreateWatchingRoomRequest request = givenRequest(startAt);
            given(profileRepository.findByMemberId(MEMBER_ID)).willReturn(Optional.of(profile));
            given(profile.getNickname()).willReturn(NICKNAME);
            given(videoResolver.resolve(request.videoUrl())).willReturn(video);
            given(room.getId()).willReturn(ROOM_ID);
            given(room.getHost()).willReturn(member);
            given(member.getId()).willReturn(MEMBER_ID);
            given(roomCreator.createWithTags(MEMBER_ID, request, video, NOW))
                    .willReturn(new CreatedWatchingRoom(room, List.of()));

            // when
            CreateWatchingRoomResponse response = service.createRoom(MEMBER_ID, request);

            // then
            assertThat(response.roomId()).isEqualTo(ROOM_ID);
            assertThat(response.host()).isEqualTo(new CreateWatchingRoomResponse.Host(MEMBER_ID, NICKNAME));
        }

        @Test
        @DisplayName("잠금 획득에 실패하면 409 예외로 응답한다")
        void createWhenLockFails_throwsConflict() {
            // given
            given(profileRepository.findByMemberId(MEMBER_ID)).willReturn(Optional.of(profile));
            given(roomCreator.createWithTags(any(), any(), any(), any()))
                    .willThrow(new PessimisticLockingFailureException("lock timeout"));

            // when & then
            assertThatThrownBy(() -> service.createRoom(MEMBER_ID, givenRequest(NOW.plusDays(1))))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_CREATE_CONFLICT));
        }

        // === given ===

        private CreateWatchingRoomRequest givenRequest(LocalDateTime startAt) {
            return new CreateWatchingRoomRequest("IVE 컴백 무대 같이 보기",
                    "https://youtube.com/watch?v=ive-attitude", true, null, MAX_PARTICIPANTS, startAt, null);
        }
    }

    @Nested
    @DisplayName("시청방 삭제")
    class DeleteRoom {

        @Test
        @DisplayName("방장이 아니면 거부하고, 아무것도 지우지 않는다")
        void deleteByNonHost_isRejectedWithoutDeleting() {
            // given
            given(watchingRoomRepository.findWithLockById(ROOM_ID)).willReturn(Optional.of(room));
            given(room.isHost(MEMBER_ID)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> service.deleteRoom(MEMBER_ID, ROOM_ID))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.NOT_WATCHING_ROOM_HOST));
            thenNothingDeleted();
        }

        @Test
        @DisplayName("진행 중이거나 종료된 방은 삭제할 수 없고, 아무것도 지우지 않는다")
        void deleteNotDeletableRoom_isRejectedWithoutDeleting() {
            // given
            given(watchingRoomRepository.findWithLockById(ROOM_ID)).willReturn(Optional.of(room));
            given(room.isHost(MEMBER_ID)).willReturn(true);
            given(room.isDeletableAt(NOW)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> service.deleteRoom(MEMBER_ID, ROOM_ID))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_NOT_DELETABLE));
            thenNothingDeleted();
        }

        @Test
        @DisplayName("방장이 시작 전 방을 삭제하면 태그와 투표를 지우고, 삭제 이벤트를 발행한 뒤 방을 지운다")
        void deleteScheduledRoom_publishesEventBeforeDeletingRoom() {
            // given
            given(room.getId()).willReturn(ROOM_ID);
            given(room.getTitle()).willReturn(ROOM_TITLE);
            given(watchingRoomRepository.findWithLockById(ROOM_ID)).willReturn(Optional.of(room));
            given(room.isHost(MEMBER_ID)).willReturn(true);
            given(room.isDeletableAt(NOW)).willReturn(true);

            // when
            service.deleteRoom(MEMBER_ID, ROOM_ID);

            // then
            InOrder inOrder = inOrder(watchingRoomTagService, pollService, watchingRoomRepository, eventPublisher);
            inOrder.verify(watchingRoomTagService).detachAll(ROOM_ID);
            inOrder.verify(pollService).deleteAllByRoomId(ROOM_ID);
            inOrder.verify(eventPublisher).publishEvent(new RoomDeletedEvent(ROOM_ID, ROOM_TITLE, null, null));
            inOrder.verify(watchingRoomRepository).delete(room);
        }

        // === then ===

        private void thenNothingDeleted() {
            then(watchingRoomTagService).shouldHaveNoInteractions();
            then(pollService).shouldHaveNoInteractions();
            then(watchingRoomRepository).should(never()).delete(any(WatchingRoom.class));
            then(eventPublisher).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("시청방 참여자 목록 조회")
    class GetRoomParticipants {

        @Test
        @DisplayName("종료된 시청방의 참여자 목록은 조회할 수 없다")
        void participantsOfEndedRoom_isRejectedWithoutRedis() {
            // given
            givenRoomWithStatus(RoomStatus.ENDED);

            // when & then
            assertThatThrownBy(() -> service.getRoomParticipants(ROOM_ID, MEMBER_ID))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED));
            then(presenceStore).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("시청방에 접속하지 않은 회원은 참여자 목록을 조회할 수 없다")
        void participantsByNotConnectedMember_isRejectedWithoutReadingList() {
            // given
            givenRoomWithStatus(RoomStatus.LIVE);
            given(presenceStore.isConnected(ROOM_ID, MEMBER_ID)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> service.getRoomParticipants(ROOM_ID, MEMBER_ID))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINED));
            then(presenceStore).should(never()).findMemberIds(any());
            then(profileRepository).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("시청방 상세 조회")
    class GetRoomDetail {

        @Test
        @DisplayName("종료된 시청방은 누적 시청 기록 수를 전체 참여자 수로 반환한다")
        void detailOfEndedRoom_countsRecordsWithoutRedis() {
            // given
            givenRoomWithStatus(RoomStatus.ENDED);
            givenHostProfile();
            given(roomParticipantRepository.countByRoomId(ROOM_ID)).willReturn(9810L);

            // when
            WatchingRoomDetailResponse response = service.getRoomDetail(ROOM_ID, MEMBER_ID);

            // then
            assertThat(response.totalParticipants()).isEqualTo(9810);
            assertThat(response.currentParticipants()).isNull();
            then(presenceStore).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방송 시작 전에는 대기 중인 참여자 수를 반환하고, 전체 참여자 수는 반환하지 않는다")
        void detailOfScheduledRoom_countsWaitingMembersFromRedis() {
            // given
            givenRoomWithStatus(RoomStatus.SCHEDULED);
            givenHostProfile();
            given(presenceStore.countMembers(ROOM_ID)).willReturn(3L);
            given(watchingRoomTagService.getDisplayNames(ROOM_ID)).willReturn(List.of("IVE", "컴백"));

            // when
            WatchingRoomDetailResponse response = service.getRoomDetail(ROOM_ID, MEMBER_ID);

            // then
            assertThat(response.currentParticipants()).isEqualTo(3);
            assertThat(response.totalParticipants()).isNull();
            assertThat(response.tags()).containsExactly("IVE", "컴백");
            then(roomParticipantRepository).shouldHaveNoInteractions();
        }

        // === given ===

        private void givenHostProfile() {
            Profile hostProfile = Profile.builder().member(member).nickname("nickname").build();
            given(room.getHost()).willReturn(member);
            given(member.getId()).willReturn(HOST_ID);
            given(profileRepository.findByMemberId(HOST_ID)).willReturn(Optional.of(hostProfile));
        }
    }

    @Nested
    @DisplayName("시청방 목록 조회")
    class GetRooms {

        private final Member host = memberWithId(HOST_ID);

        @Test
        @DisplayName("인원순이 아니면 DB 정렬 순서 그대로 담고, 인원은 Redis 값으로 채우며 집계에 없는 방은 0명이다")
        void notParticipantSort_keepsDbOrderAndFillsCountsFromRedis() {
            // given
            WatchingRoom joinableRoom = givenRoom(1L);
            WatchingRoom farFutureRoom = givenRoom(2L);
            givenCounts(Map.of(1L, 7L));
            given(watchingRoomRepository.searchRooms(any(), eq(RoomSort.LATEST), eq(PageRequest.of(0, 10))))
                    .willReturn(new PageImpl<>(List.of(farFutureRoom, joinableRoom), PageRequest.of(0, 10), 12));
            given(watchingRoomTagService.getDisplayNamesByRoomIds(List.of(2L, 1L)))
                    .willReturn(Map.of(1L, List.of("IVE", "컴백")));
            given(profileRepository.findByMemberIdIn(List.of(HOST_ID)))
                    .willReturn(List.of(Profile.builder().member(host).nickname(NICKNAME).build()));

            // when
            WatchingRoomListResponse response = service.getRooms(givenRequest(RoomSort.LATEST, 0, 10));

            // then
            assertThat(response.rooms()).extracting(WatchingRoomResponse::roomId).containsExactly(2L, 1L);
            assertThat(response.rooms()).extracting(WatchingRoomResponse::currentParticipants).containsExactly(0, 7);
            assertThat(response.rooms().get(0).tags()).isEmpty();
            assertThat(response.rooms().get(1).tags()).containsExactly("IVE", "컴백");
            assertThat(response.rooms().get(1).host().nickname()).isEqualTo(NICKNAME);
            assertThat(response.totalElements()).isEqualTo(12);
            assertThat(response.hasNext()).isTrue();
            then(watchingRoomRepository).should(never()).findFilteredRoomIds(any());
        }

        @Test
        @DisplayName("인원순은 인원이 많은 방부터 보여 주고, 인원이 같거나 집계에 없으면 DB가 준 최근 생성순을 유지한다")
        void participantSort_ordersByCountDescAndKeepsDbOrderOnTies() {
            // given
            givenCounts(Map.of(1L, 1L, 2L, 5L, 3L, 5L));
            given(watchingRoomRepository.findFilteredRoomIds(any())).willReturn(List.of(1L, 2L, 3L, 4L));
            given(watchingRoomRepository.findAllById(List.of(2L, 3L, 1L, 4L)))
                    .willReturn(List.of(givenRoom(4L), givenRoom(1L), givenRoom(3L), givenRoom(2L)));

            // when
            WatchingRoomListResponse response = service.getRooms(givenRequest(RoomSort.PARTICIPANT, 0, 10));

            // then
            assertThat(response.rooms()).extracting(WatchingRoomResponse::roomId).containsExactly(2L, 3L, 1L, 4L);
            assertThat(response.totalElements()).isEqualTo(4);
            then(watchingRoomRepository).should(never()).searchRooms(any(), any(), any());
        }

        @Test
        @DisplayName("인원순은 정렬한 뒤 요청한 페이지 위치만큼 건너뛰어 그 방들만 조회한다")
        void participantSort_skipsByPageOffsetAfterSorting() {
            // given
            givenCounts(Map.of(1L, 1L, 2L, 2L, 3L, 3L, 4L, 4L, 5L, 5L));
            given(watchingRoomRepository.findFilteredRoomIds(any())).willReturn(List.of(1L, 2L, 3L, 4L, 5L));
            given(watchingRoomRepository.findAllById(List.of(3L, 2L)))
                    .willReturn(List.of(givenRoom(2L), givenRoom(3L)));

            // when
            WatchingRoomListResponse response = service.getRooms(givenRequest(RoomSort.PARTICIPANT, 1, 2));

            // then
            assertThat(response.rooms()).extracting(WatchingRoomResponse::roomId).containsExactly(3L, 2L);
            assertThat(response.totalElements()).isEqualTo(5);
            assertThat(response.hasNext()).isTrue();
            then(watchingRoomRepository).should().findAllById(List.of(3L, 2L));
        }

        @Test
        @DisplayName("watchingNow는 입장 가능한 모든 방의 인원을 합한 값이다")
        void watchingNow_sumsCountsOfAllJoinableRoomsNotOnlyPage() {
            // given
            givenCounts(Map.of(1L, 3L, 2L, 4L, 3L, 5L));
            given(watchingRoomRepository.searchRooms(any(), eq(RoomSort.LATEST), any()))
                    .willReturn(new PageImpl<>(List.of(givenRoom(1L)), PageRequest.of(0, 1), 3));

            // when
            WatchingRoomListResponse response = service.getRooms(givenRequest(RoomSort.LATEST, 0, 1));

            // then
            assertThat(response.rooms()).hasSize(1);
            assertThat(response.watchingNow()).isEqualTo(12);
        }

        @Test
        @DisplayName("인원순에서 범위를 넘은 페이지는 빈 목록이고, 방 조회와 태그, 프로필 조회는 하지 않는다")
        void participantSortWithOutOfRangePage_returnsEmptyWithoutLoadingRooms() {
            // given
            givenCounts(Map.of(1L, 1L));
            given(watchingRoomRepository.findFilteredRoomIds(any())).willReturn(List.of(1L, 2L, 3L));

            // when
            WatchingRoomListResponse response = service.getRooms(givenRequest(RoomSort.PARTICIPANT, 1000, 100));

            // then
            assertThat(response.rooms()).isEmpty();
            assertThat(response.totalElements()).isEqualTo(3);
            assertThat(response.hasNext()).isFalse();
            then(watchingRoomRepository).should(never()).findAllById(any());
            then(watchingRoomTagService).shouldHaveNoInteractions();
            then(profileRepository).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("키워드는 태그 검색용으로 정규화해서 상태, 공개 범위와 함께 조회 조건에 담는다")
        void keyword_isNormalizedAndPassedWithFilters() {
            // given
            given(tagNormalizer.normalizeDistinct(List.of("ae spa")))
                    .willReturn(List.of(new NormalizedTag("AESPA", "ae spa")));
            given(watchingRoomRepository.searchRooms(any(), eq(RoomSort.START), any()))
                    .willReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));
            WatchingRoomListRequest request = new WatchingRoomListRequest(
                    RoomSort.START, RoomStatusFilter.LIVE, RoomVisibilityFilter.PRIVATE, " ae spa ", 0, 10);

            // when
            service.getRooms(request);

            // then
            then(watchingRoomRepository).should().searchRooms(
                    eq(new WatchingRoomSearchCondition(
                            NOW, RoomStatusFilter.LIVE, RoomVisibilityFilter.PRIVATE, "ae spa", "AESPA")),
                    eq(RoomSort.START), any());
        }

        // === given ===

        private WatchingRoomListRequest givenRequest(RoomSort sort, int page, int size) {
            return new WatchingRoomListRequest(sort, null, null, null, page, size);
        }

        private void givenCounts(Map<Long, Long> countByRoomId) {
            List<Long> joinableRoomIds = List.copyOf(countByRoomId.keySet());
            given(watchingRoomRepository.findJoinableRoomIds(NOW)).willReturn(joinableRoomIds);
            given(presenceStore.countMembersByRoomIds(joinableRoomIds)).willReturn(countByRoomId);
        }

        private WatchingRoom givenRoom(Long id) {
            WatchingRoom watchingRoom = WatchingRoom.builder()
                    .host(host)
                    .title("IVE 'ATTITUDE' 같이 보는 방")
                    .videoUrl("https://youtube.com/watch?v=ive-attitude")
                    .videoTitle("IVE 아이브 'ATTITUDE' 무대 교차편집")
                    .videoThumbnailUrl("https://img.youtube.com/vi/ive-attitude/hqdefault.jpg")
                    .videoDurationSeconds(3600)
                    .maxParticipants(100)
                    .isPublic(true)
                    .startAt(NOW.plusHours(1))
                    .build();
            ReflectionTestUtils.setField(watchingRoom, "id", id);
            return watchingRoom;
        }

        private Member memberWithId(Long id) {
            Member newMember = Member.createLocalMember("userA", "encoded-password", "userA@test.com");
            ReflectionTestUtils.setField(newMember, "id", id);
            return newMember;
        }
    }

    // === given ===

    private void givenRoomWithStatus(RoomStatus status) {
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room));
        given(room.statusAt(NOW)).willReturn(status);
    }
}