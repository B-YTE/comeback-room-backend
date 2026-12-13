package com.comebackroom.domain.reaction;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.reaction.dto.request.SendReactionRequest;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.service.WatchingRoomService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.JsonNode;

import java.lang.reflect.Type;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertAll;

// 묶음 전송 스케줄러가 실제로 200ms마다 돌아야 하므로, 이 테스트에서만 스케줄링을 켠다
@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.scheduling.enabled=true")
@DisplayName("리액션 송수신 통합 테스트 (STOMP → 묶음 → 구독자, STOMP → Kafka → DB)")
class ReactionSendReceiveIntegrationTest {

    private static final long TIMEOUT_SECONDS = 15;
    private static final String ERROR_DESTINATION = "/user/sub/errors";

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private WatchingRoomService watchingRoomService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProfileRepository profileRepository;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private RoomParticipantRepository roomParticipantRepository;
    @Autowired
    private ReactionRepository reactionRepository;
    @Autowired
    private SimpUserRegistry simpUserRegistry;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private Clock clock;

    private final List<StompSession> sessions = new ArrayList<>();
    private WebSocketStompClient stompClient;
    private StompSession session;
    private Member member;
    private Long roomId;

    @BeforeEach
    void setUp() throws Exception {
        member = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        profileRepository.save(Profile.builder().member(member).nickname("사자").build());
        // 2분 전에 시작한 방 (LIVE) → 재생 위치가 약 120초
        roomId = watchingRoomRepository.save(
                createRoom(member, LocalDateTime.now(clock).minusMinutes(2))).getId();

        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter());
        session = connect(issueTicket(roomId));
    }

    @AfterEach
    void tearDown() {
        sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
        stompClient.stop();
        reactionRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch(); // LIVE 방 참가는 시청 기록을 남긴다
        watchingRoomRepository.deleteAllInBatch();
        profileRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("SEND한 리액션은 200ms 묶음으로 구독자에게 전달되고, Kafka를 거쳐 재생 위치와 함께 저장된다")
    void sentReactionsArriveAsBurstAndAreSaved() {
        // given
        BlockingQueue<JsonNode> bursts = subscribe(session, reactionsDestination(roomId));

        // when: HEART 2개, FIRE 1개
        sendReaction(session, roomId, "HEART");
        sendReaction(session, roomId, "HEART");
        sendReaction(session, roomId, "FIRE");

        // then 1: 묶음은 틱 경계에 따라 나뉘어 올 수 있으므로 합계가 3이 될 때까지 모은다
        List<JsonNode> received = new ArrayList<>();
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS)).untilAsserted(() -> {
            bursts.drainTo(received);
            assertThat(totalOf(sumCounts(received))).isEqualTo(3);
        });
        Map<ReactionType, Integer> counts = sumCounts(received);
        JsonNode first = received.getFirst();

        assertAll(
                () -> assertThat(first.get("type").asString()).isEqualTo("REACTION_BURST"),
                () -> assertThat(first.get("roomId").asLong()).isEqualTo(roomId),
                () -> assertThat(counts.get(ReactionType.HEART)).isEqualTo(2),
                () -> assertThat(counts.get(ReactionType.FIRE)).isEqualTo(1),
                () -> assertThat(counts.get(ReactionType.LAUGH)).isZero(),
                // 명세: 들어오지 않은 종류도 0으로 채워 5종을 모두 담는다
                () -> assertThat(received).allSatisfy(burst -> {
                    JsonNode burstCounts = burst.get("payload").get("counts");
                    for (ReactionType type : ReactionType.values()) {
                        assertThat(burstCounts.has(type.name())).isTrue();
                    }
                })
        );

        // then 2: Kafka Consumer가 저장할 때까지 기다린 뒤 테이블에서 바로 읽는다
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS)).until(() -> countInRoom(roomId) == 3);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT reaction_type, video_position_seconds FROM reactions WHERE room_id = ?", roomId);

        assertAll(
                () -> assertThat(rows).extracting(row -> row.get("reaction_type"))
                        .containsExactlyInAnyOrder("HEART", "HEART", "FIRE"),
                () -> assertThat(rows).extracting(row -> (Integer) row.get("video_position_seconds"))
                        .allSatisfy(position -> assertThat(position).isBetween(120, 180))
        );
    }

    @Test
    @DisplayName("지원하지 않는 종류를 보내면 개인 오류 큐로 INVALID_REACTION_TYPE을 받고 연결은 유지된다")
    void invalidReactionTypeSendsErrorToSender() throws Exception {
        // given
        BlockingQueue<JsonNode> errors = subscribe(session, ERROR_DESTINATION);
        String destination = reactionsSendDestination(roomId);

        // when: 실제 JSON 변환기를 거쳐도 INVALID_INPUT_VALUE가 아니라 명세의 코드가 나와야 한다
        session.send(destination, new SendReactionRequest("ANGRY"));

        // then
        JsonNode error = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(error).as("개인 오류 큐로 오류가 도착해야 한다").isNotNull();

        assertAll(
                () -> assertThat(error.get("code").asString()).isEqualTo("INVALID_REACTION_TYPE"),
                () -> assertThat(error.get("destination").asString()).isEqualTo(destination),
                () -> assertThat(session.isConnected()).isTrue()
        );
    }

    @Test
    @DisplayName("시작 전인 방에 보내면 개인 오류 큐로 WATCHING_ROOM_NOT_STARTED를 받는다")
    void reactionBeforeStartIsRejected() throws Exception {
        // given: 10분 뒤 시작하는 방 (시작 30분 전부터 입장 가능)
        Long scheduledRoomId = watchingRoomRepository.save(
                createRoom(member, LocalDateTime.now(clock).plusMinutes(10))).getId();
        StompSession waitingSession = connect(issueTicket(scheduledRoomId));
        BlockingQueue<JsonNode> errors = subscribe(waitingSession, ERROR_DESTINATION);

        // when
        waitingSession.send(reactionsSendDestination(scheduledRoomId), new SendReactionRequest("HEART"));

        // then
        JsonNode error = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(error).as("개인 오류 큐로 오류가 도착해야 한다").isNotNull();
        assertThat(error.get("code").asString()).isEqualTo("WATCHING_ROOM_NOT_STARTED");
    }

    @Test
    @DisplayName("연결한 방이 아닌 방으로 보내면 NOT_ROOM_PARTICIPANT를 받고, 연결은 유지된다")
    void reactionToOtherRoomIsRejected() throws Exception {
        // given
        BlockingQueue<JsonNode> errors = subscribe(session, ERROR_DESTINATION);
        String destination = reactionsSendDestination(roomId + 1);

        // when
        session.send(destination, new SendReactionRequest("HEART"));

        // then
        JsonNode error = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(error).as("개인 오류 큐로 오류가 도착해야 한다").isNotNull();

        assertAll(
                () -> assertThat(error.get("code").asString()).isEqualTo("NOT_ROOM_PARTICIPANT"),
                () -> assertThat(error.get("destination").asString()).isEqualTo(destination),
                () -> assertThat(session.isConnected()).isTrue()
        );
    }

    @Test
    @DisplayName("한꺼번에 15개를 보내면 REACTION_RATE_LIMITED를 한 번만 받고, 통과한 리액션만 묶음과 DB에 반영된다")
    void burstOfReactionsIsRateLimited() throws Exception {
        // given
        BlockingQueue<JsonNode> errors = subscribe(session, ERROR_DESTINATION);
        BlockingQueue<JsonNode> bursts = subscribe(session, reactionsDestination(roomId));

        // when: 통 크기(10개)보다 많이 한꺼번에 보낸다
        for (int i = 0; i < 15; i++) {
            sendReaction(session, roomId, "HEART");
        }

        // then 1: 오류는 처음 거절될 때 한 번만 오고, 연결은 유지된다
        JsonNode error = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(error).as("개인 오류 큐로 오류가 도착해야 한다").isNotNull();
        assertThat(error.get("code").asString()).isEqualTo("REACTION_RATE_LIMITED");
        assertThat(errors.poll(500, TimeUnit.MILLISECONDS)).as("1초 안에 두 번째 오류는 오지 않아야 한다").isNull();
        assertThat(session.isConnected()).isTrue();

        // then 2: 1초 기다려 묶음이 모두 온 뒤, 묶음 합계와 저장 수가 같아질 때까지 기다린다
        //         통에 10개가 있었고, 보내는 동안 채워진 몇 개가 더 통과할 수 있다
        List<JsonNode> received = new ArrayList<>();
        await().pollDelay(Duration.ofSeconds(1))
                .atMost(Duration.ofSeconds(TIMEOUT_SECONDS))
                .untilAsserted(() -> {
                    bursts.drainTo(received);
                    long saved = countInRoom(roomId);
                    assertThat(saved).isBetween(10L, 14L);
                    assertThat((long) totalOf(sumCounts(received))).isEqualTo(saved);
                });
    }

    private void sendReaction(StompSession target, Long targetRoomId, String reactionType) {
        target.send(reactionsSendDestination(targetRoomId), new SendReactionRequest(reactionType));
    }

    private String reactionsSendDestination(Long targetRoomId) {
        return "/pub/watching-rooms/" + targetRoomId + "/reactions";
    }

    private String reactionsDestination(Long targetRoomId) {
        return "/sub/watching-rooms/" + targetRoomId + "/reactions";
    }

    // 받은 묶음들의 개수를 종류별로 더한다. 들어오지 않은 종류는 0에서 시작한다
    private Map<ReactionType, Integer> sumCounts(List<JsonNode> bursts) {
        Map<ReactionType, Integer> sum = new EnumMap<>(ReactionType.class);
        for (ReactionType type : ReactionType.values()) {
            sum.put(type, 0);
        }
        for (JsonNode burst : bursts) {
            JsonNode counts = burst.get("payload").get("counts");
            for (ReactionType type : ReactionType.values()) {
                sum.merge(type, counts.get(type.name()).asInt(), Integer::sum);
            }
        }
        return sum;
    }

    private int totalOf(Map<ReactionType, Integer> counts) {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }

    private long countInRoom(Long targetRoomId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reactions WHERE room_id = ?", Long.class, targetRoomId);
    }

    private StompSession connect(String ticket) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("ticket", ticket);
        StompSession connected = stompClient.connectAsync(
                "ws://localhost:" + port + "/ws/watching-rooms",
                new WebSocketHttpHeaders(),
                connectHeaders,
                new StompSessionHandlerAdapter() {
                }
        ).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        sessions.add(connected);
        return connected;
    }

    // 참가 API로 좌석 예약 + ticket 발급 (실제 클라이언트와 같은 순서)
    private String issueTicket(Long targetRoomId) {
        return watchingRoomService
                .joinRoom(targetRoomId, member.getId(), new JoinWatchingRoomRequest(null))
                .ticket();
    }

    // 구독하고, 서버에 이 구독이 등록될 때까지(같은 주소의 구독 수가 늘어날 때까지) 기다린 뒤 큐를 돌려준다
    private BlockingQueue<JsonNode> subscribe(StompSession target, String destination) {
        int before = subscriptionCount(destination);
        BlockingQueue<JsonNode> queue = new LinkedBlockingQueue<>();
        target.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return JsonNode.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                queue.add((JsonNode) payload);
            }
        });
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS))
                .until(() -> subscriptionCount(destination) > before);
        return queue;
    }

    private int subscriptionCount(String destination) {
        return simpUserRegistry.findSubscriptions(
                subscription -> destination.equals(subscription.getDestination())).size();
    }

    private WatchingRoom createRoom(Member host, LocalDateTime startAt) {
        return WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(3600)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build();
    }
}
