package com.comebackroom.domain.watchingroom.presence;

import org.junit.jupiter.api.*;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
public class RoomPresenceStoreTest {

    private static final Instant START_TIME = Instant.parse("2026-11-01T00:00:00Z");
    private static final Long MEMBER_ID = 1L;
    private static final String TAB_A = "tab-a";
    private static final String TAB_B = "tab-b";
    private static final int REFRESH_ROUNDS = 200;
    private static final int MAX_PARTICIPANTS = 5;
    private static final Duration HOLD = Duration.ofSeconds(10);

    // 컨테이너를 공유하는 테스트끼리 겹치지 않도록 매번 새 id 발급
    private static final AtomicLong ROOM_ID_SEQUENCE = new AtomicLong();
    // 테스트마다 새 인스턴스를 만들며 방 번호 새로 생성
    private final Long roomId = ROOM_ID_SEQUENCE.incrementAndGet();

    @Container
    static GenericContainer<?> redis =
            new GenericContainer<>(DockerImageName.parse("redis:7"))
                    .withExposedPorts(6379);
    static LettuceConnectionFactory connectionFactory;

    private final MutableClock clock = new MutableClock(START_TIME);
    private RoomPresenceStore store;

    @BeforeAll
    static void connectRedis() {
        connectionFactory = new LettuceConnectionFactory(
                redis.getHost(), redis.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
    }

    @AfterAll
    static void disconnectRedis() {
        connectionFactory.destroy();
    }

    @BeforeEach
    void setUp() {
        store = new RoomPresenceStore(
                new StringRedisTemplate(connectionFactory), clock
        );
    }


    @Test
    @DisplayName("예약한 회원이 연결하면 방 인원이 1명이 되고, 해제하면 0명이 된다")
    void connectAndDisconnect_changesCountOneThenZero() {
        // given
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();

        // when
        ConnectResult joined = store.connect(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(joined).isEqualTo(ConnectResult.JOINED);
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
        assertThat(store.findMemberIds(roomId)).containsExactly(MEMBER_ID);

        // when
        boolean left = store.disconnect(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(left).isTrue();
        assertThat(store.countMembers(roomId)).isZero();
    }

    @Test
    @DisplayName("같은 회원이 탭 2개로 접속해도 인원은 1명이고, 두 번째 탭은 예약 없이도 받아 준다")
    void connectWithTwoTabs_countsMemberOnce() {
        // given
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();

        // when
        ConnectResult firstTabJoined = store.connect(roomId, MEMBER_ID, TAB_A);
        ConnectResult secondTabJoined = store.connect(roomId, MEMBER_ID, TAB_B);

        // then
        assertThat(firstTabJoined).isEqualTo(ConnectResult.JOINED);
        assertThat(secondTabJoined).isEqualTo(ConnectResult.ALREADY_JOINED);
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("탭 하나가 나가도 다른 탭이 남아있으면 접속 중이고, 모든 탭이 나가면 인원에서 빠진다")
    void disconnectOneOfTwoTabs_keepsMemberUntilLastTab() {
        // given
        givenConnected(roomId, MEMBER_ID, TAB_A);
        store.connect(roomId, MEMBER_ID, TAB_B);

        // when
        boolean leftAfterFirstTab = store.disconnect(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(leftAfterFirstTab).isFalse();
        assertThat(store.countMembers(roomId)).isEqualTo(1L);

        // when
        boolean leftAfterLastTab = store.disconnect(roomId, MEMBER_ID, TAB_B);

        // then
        assertThat(leftAfterLastTab).isTrue();
        assertThat(store.countMembers(roomId)).isZero();
    }

    @Test
    @DisplayName("같은 회원이 서로 다른 방에 접속하면 각 방에서 따로 카운트한다")
    void connectToDifferentRooms_countsEachRoomSeparately() {
        // given
        Long otherRoomId = ROOM_ID_SEQUENCE.incrementAndGet();

        // when
        givenConnected(roomId, MEMBER_ID, TAB_A);
        givenConnected(otherRoomId, MEMBER_ID, TAB_B);

        // then
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
        assertThat(store.countMembers(otherRoomId)).isEqualTo(1L);

        // when
        store.disconnect(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(store.countMembers(roomId)).isZero();
        assertThat(store.countMembers(otherRoomId)).isEqualTo(1L);
    }

    @Test
    @Timeout(10)
    @DisplayName("같은 회원이 탭 2개로 동시에 접속하면 두 탭이 모두 기록되며 인원은 1명으로 카운트된다")
    void connectTwoTabsConcurrently_recordsBothTabs() throws Exception {
        // given
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();
        List<ConnectResult> results = new CopyOnWriteArrayList<>();

        // when
        runConcurrently(
                () -> results.add(store.connect(roomId, MEMBER_ID, TAB_A)),
                () -> results.add(store.connect(roomId, MEMBER_ID, TAB_B))
        );

        // then
        assertThat(results).containsExactlyInAnyOrder(ConnectResult.JOINED, ConnectResult.ALREADY_JOINED);
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
        assertThat(store.disconnect(roomId, MEMBER_ID, TAB_A)).isFalse();
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
    }

    @Test
    @Timeout(30)
    @DisplayName("탭을 나가는 것과 새 탭으로 들어오는 것이 동시에 일어나도 연결 결과와 최종 인원이 항상 일치한다")
    void disconnectAndConnectConcurrently_keepsCountConsistentWithResult() throws Exception {
        for (int round = 0; round < REFRESH_ROUNDS; round++) {
            // given
            Long refreshRoomId = ROOM_ID_SEQUENCE.incrementAndGet();
            givenConnected(refreshRoomId, MEMBER_ID, TAB_A);
            AtomicReference<ConnectResult> connectResult = new AtomicReference<>();

            // when
            runConcurrently(
                    () -> store.disconnect(refreshRoomId, MEMBER_ID, TAB_A),
                    () -> connectResult.set(store.connect(refreshRoomId, MEMBER_ID, TAB_B))
            );

            // then
            long expectedCount = connectResult.get() == ConnectResult.NO_SEAT ? 0L : 1L;
            assertThat(store.countMembers(refreshRoomId)).as("round %d", round)
                    .isEqualTo(expectedCount);
        }
    }

    @Test
    @DisplayName("연결한 회원은 접속 중이고, 해제하면 접속 중이 아니다")
    void isConnected_trueAfterConnectAndFalseAfterDisconnect() {
        // given
        givenConnected(roomId, MEMBER_ID, TAB_A);

        // when & then
        assertThat(store.isConnected(roomId, MEMBER_ID)).isTrue();

        store.disconnect(roomId, MEMBER_ID, TAB_A);
        assertThat(store.isConnected(roomId, MEMBER_ID)).isFalse();
    }

    @Test
    @DisplayName("하트비트 없이 접속 유효 시간(LEASE)이 지나면 접속 중이 아니다")
    void isConnected_falseAfterLeaseWithoutHeartbeat() {
        // given
        givenConnected(roomId, MEMBER_ID, TAB_A);

        // when & then
        clock.advance(RoomPresenceStore.LEASE.minusSeconds(1));
        assertThat(store.isConnected(roomId, MEMBER_ID)).isTrue();

        // when & then
        clock.advance(Duration.ofSeconds(2));
        assertThat(store.isConnected(roomId, MEMBER_ID)).isFalse();
    }

    @Test
    @DisplayName("예약만 하고 아직 연결하지 않은 회원도 입장한 것으로 본다")
    void isConnectedOrReserved_trueWhenOnlyReserved() {
        // given: 참가 API 직후, 웹소켓 연결 전
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();

        // when & then
        assertThat(store.isConnected(roomId, MEMBER_ID)).isFalse();
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isTrue();
    }

    @Test
    @DisplayName("예약 후 연결한 회원은 입장한 것으로 본다")
    void isConnectedOrReserved_trueWhenConnected() {
        // given: 연결하면 예약이 접속으로 옮겨진다
        givenConnected(roomId, MEMBER_ID, TAB_A);

        // when & then
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isTrue();
    }

    @Test
    @DisplayName("예약 만료 1ms 전까지는 입장한 것으로 보고, 만료 시각이 되면 입장하지 않은 것으로 본다")
    void isConnectedOrReserved_falseWhenReservationExpired() {
        // given
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();

        // when & then: 만료 1ms 전
        clock.advance(HOLD.minusMillis(1));
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isTrue();

        // when & then: 만료 시각 (만료 시각 <= 지금이면 만료, 연결 스크립트와 같은 기준)
        clock.advance(Duration.ofMillis(1));
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isFalse();
    }

    @Test
    @DisplayName("하트비트 없이 접속 유효 시간(LEASE)이 지나면 입장하지 않은 것으로 보고, 경계는 isConnected와 같다")
    void isConnectedOrReserved_followsLeaseBoundaryOfIsConnected() {
        // given
        givenConnected(roomId, MEMBER_ID, TAB_A);

        // when & then: 마지막 확인 후 정확히 LEASE (기준 시각과 같으면 접속 중)
        clock.advance(RoomPresenceStore.LEASE);
        assertThat(store.isConnected(roomId, MEMBER_ID)).isTrue();
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isTrue();

        // when & then: 1ms 더 지나면
        clock.advance(Duration.ofMillis(1));
        assertThat(store.isConnected(roomId, MEMBER_ID)).isFalse();
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isFalse();
    }

    @Test
    @DisplayName("모든 탭이 나간 회원은 입장하지 않은 것으로 보고, 다시 예약하면 연결 전이라도 입장한 것으로 본다")
    void isConnectedOrReserved_afterLeaveAndRejoin() {
        // given: 대기 중 입장했다가 나감
        givenConnected(roomId, MEMBER_ID, TAB_A);
        assertThat(store.disconnect(roomId, MEMBER_ID, TAB_A)).isTrue();

        // when & then: 나간 상태
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isFalse();

        // when & then: 다시 참가 API 호출 (예약)
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isTrue();
    }

    @Test
    @DisplayName("다른 방에 접속하거나 예약한 회원은 이 방에 입장하지 않은 것으로 본다")
    void isConnectedOrReserved_falseForOtherRoom() {
        // given
        Long otherRoomId = ROOM_ID_SEQUENCE.incrementAndGet();
        Long reservedMemberId = 2L;
        givenConnected(otherRoomId, MEMBER_ID, TAB_A);
        assertThat(store.reserve(otherRoomId, reservedMemberId, MAX_PARTICIPANTS, HOLD)).isTrue();

        // when & then
        assertThat(store.isConnectedOrReserved(roomId, MEMBER_ID)).isFalse();
        assertThat(store.isConnectedOrReserved(roomId, reservedMemberId)).isFalse();
    }

    @Test
    @DisplayName("하트비트 없이 접속 유효 시간(LEASE)이 지나면 인원에서 빠진다")
    void noHeartbeat_removesMemberAfterLease() {
        // given
        givenConnected(roomId, MEMBER_ID, TAB_A);

        // when
        clock.advance(RoomPresenceStore.LEASE.minusSeconds(1));

        // then
        assertThat(store.countMembers(roomId)).isEqualTo(1L);

        // when
        clock.advance(Duration.ofSeconds(2));

        // then
        assertThat(store.countMembers(roomId)).isZero();
        assertThat(store.findMemberIds(roomId)).isEmpty();
    }

    @Test
    @DisplayName("하트비트를 보내는 같은 회원의 탭 A와 끊긴 탭 B가 있으면 탭 B는 정리되고 회원은 유지된다")
    void heartbeatOfOneTab_cleansUpDeadTabAndKeepsMember() {
        // given
        givenConnected(roomId, MEMBER_ID, TAB_A);
        store.connect(roomId, MEMBER_ID, TAB_B);

        // when
        clock.advance(Duration.ofSeconds(20));
        boolean firstHeartbeat = store.heartbeat(roomId, MEMBER_ID, TAB_A);
        clock.advance(Duration.ofSeconds(20));
        boolean secondHeartbeat = store.heartbeat(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(firstHeartbeat).isTrue();
        assertThat(secondHeartbeat).isTrue();
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
        assertThat(store.disconnect(roomId, MEMBER_ID, TAB_A)).isTrue();
        assertThat(store.countMembers(roomId)).isZero();
    }

    @Test
    @Timeout(10)
    @DisplayName("자리가 1개 남은 방에 100명이 동시에 예약하면 1명만 성공한다")
    void reserveConcurrently_grantsOnlyRemainingSeats() throws Exception {
        // given
        for (long memberId = 101; memberId <= 104; memberId++) {
            givenConnected(roomId, memberId, "tab-" + memberId);
        }
        AtomicInteger granted = new AtomicInteger();
        Runnable[] tasks = LongStream.rangeClosed(1, 100)
                .<Runnable>mapToObj(memberId ->
                        () -> {
                            if (store.reserve(roomId, memberId, MAX_PARTICIPANTS, HOLD)) {
                                granted.incrementAndGet();
                            }
                        })
                .toArray(Runnable[]::new);

        // when
        runConcurrently(tasks);

        // then
        assertThat(granted.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("정원이 찬 방에서 접속 중인 회원이 다시 예약하면 추가 자리가 생기지 않는다")
    void reserveByConnectedMember_doesNotTakeExtraSeat() {
        // given
        for (long memberId = 1; memberId <= MAX_PARTICIPANTS; memberId++) {
            givenConnected(roomId, memberId, "tab-" + memberId);
        }

        // when & then
        assertThat(store.reserve(roomId, 1L, MAX_PARTICIPANTS, HOLD)).isTrue();
        assertThat(store.reserve(roomId, 99L, MAX_PARTICIPANTS, HOLD)).isFalse();

        store.disconnect(roomId, 2L, "tab-2");
        assertThat(store.reserve(roomId, 99L, MAX_PARTICIPANTS, HOLD)).isTrue();
    }

    @Test
    @DisplayName("예약만 하고 연결하지 않으면 hold가 지난 후 다시 자리가 생긴다")
    void reserveWithoutConnect_releasesSeatAfterHold() {
        // given
        assertThat(store.reserve(roomId, 1L, 1, HOLD)).isTrue();

        // when & then
        clock.advance(HOLD.minusSeconds(1));
        assertThat(store.reserve(roomId, 2L, 1, HOLD)).isFalse();

        clock.advance(Duration.ofSeconds(2));
        assertThat(store.reserve(roomId, 2L, 1, HOLD)).isTrue();
    }

    @Test
    @DisplayName("예약한 회원이 연결하면 예약이 접속으로 바뀌어 자리를 두 번 차지하지 않는다")
    void connectAfterReserve_movesReservationToMember() {
        // given
        store.reserve(roomId, 1L, 3, HOLD);
        store.connect(roomId, 1L, TAB_A);
        store.reserve(roomId, 2L, 3, HOLD);

        // when
        boolean third = store.reserve(roomId, 3L, 3, HOLD);
        boolean fourth = store.reserve(roomId, 4L, 3, HOLD);

        // then
        assertThat(third).isTrue();
        assertThat(fourth).isFalse();
    }

    @Test
    @DisplayName("예약이 없는 회원이 연결하면 연결을 거절하고 아무것도 기록하지 않는다")
    void connectWithoutReservation_isRejectedWithoutRecording() {
        // when
        ConnectResult result = store.connect(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(result).isEqualTo(ConnectResult.NO_SEAT);
        assertThat(store.countMembers(roomId)).isZero();
        assertThat(store.isConnected(roomId, MEMBER_ID)).isFalse();
        assertThat(store.heartbeat(roomId, MEMBER_ID, TAB_A)).isFalse();
    }

    @Test
    @DisplayName("예약이 만료되기 직전(1ms 전) 연결을 요청하면 승낙한다")
    void connectJustBeforeHoldExpires_isAdmitted() {
        // given
        assertThat(store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD)).isTrue();

        // when
        clock.advance(HOLD.minusMillis(1));
        ConnectResult result = store.connect(roomId, MEMBER_ID, TAB_A);

        // then
        assertThat(result).isEqualTo(ConnectResult.JOINED);
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("예약이 만료되어 다른 회원이 자리를 잡았다면 먼저 예약했던 회원의 연결은 거절된다")
    void connectAfterHoldExpiredAndSeatTaken_isRejectedAndKeepsCapacity() {
        // given
        assertThat(store.reserve(roomId, 1L, 1, HOLD)).isTrue();
        clock.advance(HOLD.plusSeconds(1));
        assertThat(store.reserve(roomId, 2L, 1, HOLD)).isTrue();

        // when
        ConnectResult expiredMemberResult = store.connect(roomId, 1L, TAB_A);
        ConnectResult seatOwnerResult = store.connect(roomId, 2L, TAB_B);

        // then
        assertThat(expiredMemberResult).isEqualTo(ConnectResult.NO_SEAT);
        assertThat(seatOwnerResult).isEqualTo(ConnectResult.JOINED);
        assertThat(store.countMembers(roomId)).isEqualTo(1L);
        assertThat(store.findMemberIds(roomId)).containsExactly(2L);
    }

    @Test
    @DisplayName("방의 접속 기록을 지우면 접속자, 예약, 탭 기록이 모두 사라지고 다른 방은 그대로다")
    void clearRoom_removesEveryRecordOfRoomOnly() {
        // given
        Long otherRoomId = ROOM_ID_SEQUENCE.incrementAndGet();
        givenConnected(roomId, 1L, TAB_A);
        givenConnected(roomId, 2L, TAB_A);
        assertThat(store.reserve(roomId, 3L, MAX_PARTICIPANTS, HOLD)).isTrue();
        givenConnected(otherRoomId, 1L, TAB_A);
        assertThat(keysOf(roomId)).hasSize(4);

        // when
        store.clearRoom(roomId);

        // then
        assertThat(keysOf(roomId)).isEmpty();
        assertThat(store.countMembers(roomId)).isZero();
        assertThat(store.countMembers(otherRoomId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("여러 방의 인원을 한 번에 조회하면 방별 인원이 맞고, 접속자가 없는 방은 0명이다")
    void countMembersByRoomIds_returnsCountPerRoomAndZeroForEmptyRoom() {
        // given
        Long roomA = ROOM_ID_SEQUENCE.incrementAndGet();
        Long roomB = ROOM_ID_SEQUENCE.incrementAndGet();
        Long emptyRoom = ROOM_ID_SEQUENCE.incrementAndGet();
        join(roomA, 1L);
        join(roomA, 2L);
        join(roomB, 1L);

        // when
        Map<Long, Long> counts = store.countMembersByRoomIds(List.of(roomA, roomB, emptyRoom));

        // then
        assertThat(counts).containsEntry(roomA, 2L)
                .containsEntry(roomB, 1L)
                .containsEntry(emptyRoom, 0L)
                .hasSize(3);
    }

    @Test
    @DisplayName("하트비트 없이 접속 유효 시간(LEASE)이 지난 회원은 여러 방 인원 조회에서도 빠진다")
    void countMembersByRoomIds_excludesMembersPastLease() {
        // given
        Long expiredRoom = ROOM_ID_SEQUENCE.incrementAndGet();
        Long aliveRoom = ROOM_ID_SEQUENCE.incrementAndGet();
        join(expiredRoom, 1L);
        clock.advance(RoomPresenceStore.LEASE.plusSeconds(1));
        join(aliveRoom, 2L);

        // when
        Map<Long, Long> counts = store.countMembersByRoomIds(List.of(expiredRoom, aliveRoom));

        // then
        assertThat(counts).containsEntry(expiredRoom, 0L)
                .containsEntry(aliveRoom, 1L);
    }

    @Test
    @DisplayName("방 id 목록이 비어 있으면 빈 결과를 돌려준다")
    void countMembersByRoomIds_returnsEmptyMapForEmptyList() {
        // when
        Map<Long, Long> counts = store.countMembersByRoomIds(List.of());

        // then
        assertThat(counts).isEmpty();
    }

    @Test
    @DisplayName("여러 방 인원 조회 결과는 방 하나씩 조회한 countMembers와 같다")
    void countMembersByRoomIds_matchesSingleRoomCount() {
        // given
        Long roomA = ROOM_ID_SEQUENCE.incrementAndGet();
        Long roomB = ROOM_ID_SEQUENCE.incrementAndGet();
        join(roomA, 1L);
        join(roomB, 1L);
        join(roomB, 2L);

        // when
        Map<Long, Long> counts = store.countMembersByRoomIds(List.of(roomA, roomB));

        // then
        assertThat(counts.get(roomA)).isEqualTo(store.countMembers(roomA));
        assertThat(counts.get(roomB)).isEqualTo(store.countMembers(roomB));
    }

    @Test
    @DisplayName("시작 대상은 접속 중인 회원과 유효한 예약을 가진 회원을 모두 포함한다")
    void findStartTargetMemberIds_includesConnectedAndReservedMembers() {
        // given
        Long reservedMemberId = 2L;
        store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD);
        store.connect(roomId, MEMBER_ID, TAB_A);
        store.reserve(roomId, reservedMemberId, MAX_PARTICIPANTS, HOLD);

        // when
        Set<Long> targets = store.findStartTargetMemberIds(roomId);

        // then
        assertThat(targets).containsExactlyInAnyOrder(MEMBER_ID, reservedMemberId);
    }

    @Test
    @DisplayName("예약 만료 시각이 된 예약은 시작 대상에서 빠진다")
    void findStartTargetMemberIds_excludesExpiredReservation() {
        // given
        store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD);
        clock.advance(HOLD);

        // when
        Set<Long> targets = store.findStartTargetMemberIds(roomId);

        // then
        assertThat(targets).isEmpty();
    }

    @Test
    @DisplayName("하트비트 없이 접속 유효 시간(LEASE)이 지난 회원은 시작 대상에서 빠진다")
    void findStartTargetMemberIds_excludesMemberAfterLease() {
        // given
        store.reserve(roomId, MEMBER_ID, MAX_PARTICIPANTS, HOLD);
        store.connect(roomId, MEMBER_ID, TAB_A);
        clock.advance(RoomPresenceStore.LEASE.plusSeconds(1));

        // when
        Set<Long> targets = store.findStartTargetMemberIds(roomId);

        // then
        assertThat(targets).isEmpty();
    }

    @Test
    @DisplayName("아무도 없는 방의 시작 대상은 빈 목록이다")
    void findStartTargetMemberIds_returnsEmptyForEmptyRoom() {
        // when
        Set<Long> targets = store.findStartTargetMemberIds(roomId);

        // then
        assertThat(targets).isEmpty();
    }


    // === given ===

    private void givenConnected(Long roomId, Long memberId, String tabId) {
        assertThat(store.reserve(roomId, memberId, MAX_PARTICIPANTS, HOLD)).isTrue();
        assertThat(store.connect(roomId, memberId, tabId)).isNotEqualTo(ConnectResult.NO_SEAT);
    }

    private Set<String> keysOf(Long roomId) {
        return new StringRedisTemplate(connectionFactory).keys("presence:room:" + roomId + ":*");
    }

    private void join(Long roomId, Long memberId) {
        assertThat(store.reserve(roomId, memberId, MAX_PARTICIPANTS, HOLD)).isTrue();
        assertThat(store.connect(roomId, memberId, TAB_A)).isEqualTo(ConnectResult.JOINED);
    }

    private void runConcurrently(Runnable... tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        CountDownLatch ready = new CountDownLatch(tasks.length);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (Runnable task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    task.run();
                    return null;
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdown();
        }
    }

    private static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            this.now = this.now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
