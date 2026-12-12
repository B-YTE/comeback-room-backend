package com.comebackroom.domain.chat;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.dto.request.SendChatRequest;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.service.WatchingRoomService;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static com.comebackroom.global.config.KafkaTopicConfig.ROOM_ACTIVITY_TOPIC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertAll;

@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DisplayName("채팅 송수신 통합 테스트 (STOMP → Kafka → DB → 구독자)")
class ChatSendReceiveIntegrationTest {

    private static final long TIMEOUT_SECONDS = 15;
    private static final String ERROR_DESTINATION = "/user/sub/errors";

    @TestConfiguration(proxyBeanMethods = false)
    static class KeyRecorderConfiguration {

        @Bean
        KeyRecorder keyRecorder() {
            return new KeyRecorder();
        }
    }

    // room-activity에 실제로 어떤 key로 발행됐는지 기록한다
    static class KeyRecorder {

        private final List<ConsumerRecord<String, RoomActivityMessage>> records = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = ROOM_ACTIVITY_TOPIC, groupId = "chat-e2e-key-recorder")
        void record(ConsumerRecord<String, RoomActivityMessage> record) {
            records.add(record);
        }

        List<ConsumerRecord<String, RoomActivityMessage>> recordsOf(Long roomId) {
            return records.stream()
                    .filter(record -> roomId.equals(record.value().roomId()))
                    .toList();
        }
    }

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private WatchingRoomService watchingRoomService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private ChatRepository chatRepository;
    @Autowired private SimpUserRegistry simpUserRegistry;
    @Autowired private KeyRecorder keyRecorder;
    @Autowired
    private Clock clock;

    private WebSocketStompClient stompClient;
    private StompSession session;
    private Member host;
    private Long roomId;

    @BeforeEach
    void setUp() throws Exception {
        host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        profileRepository.save(Profile.builder().member(host).nickname("사자").build());
        // 2분 전에 시작한 방 (LIVE) → 채팅 재생 위치가 약 120초
        roomId = watchingRoomRepository.save(
                createRoom(host, LocalDateTime.now(clock).minusMinutes(2))).getId();

        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter()); // 보낼 때와 받을 때 JSON 변환

        // 실제 클라이언트와 같은 순서: 참가 API로 좌석 예약 + ticket 발급 → ticket으로 STOMP 연결
        String ticket = watchingRoomService
                .joinRoom(roomId, host.getId(), new JoinWatchingRoomRequest(null))
                .ticket();
        session = connect(issueTicket());
    }

    @AfterEach
    void tearDown() {
        if (session != null && session.isConnected()) {
            session.disconnect();
        }
        stompClient.stop();
        chatRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch(); // LIVE 방 참가는 시청 기록을 남긴다
        watchingRoomRepository.deleteAllInBatch();
        profileRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("SEND한 채팅은 Kafka를 거쳐 저장되고, 구독자에게 CHAT_MESSAGE로 전달된다")
    void sentChatIsSavedAndDeliveredToSubscribers() throws Exception {
        // given
        BlockingQueue<JsonNode> received = subscribe("/sub/watching-rooms/" + roomId + "/chats");

        // when
        session.send("/pub/watching-rooms/" + roomId + "/chats", new SendChatRequest("  여기 너무 좋다ㅠㅠ  "));

        // then
        JsonNode message = received.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(message).as("구독 주소로 채팅이 도착해야 한다").isNotNull();
        JsonNode payload = message.get("payload");
        Chat saved = chatRepository.findAll().getFirst();

        assertAll(
                () -> assertThat(message.get("type").asString()).isEqualTo("CHAT_MESSAGE"),
                () -> assertThat(message.get("roomId").asLong()).isEqualTo(roomId),
                () -> assertThat(payload.get("chatId").asLong()).isEqualTo(saved.getId()),
                () -> assertThat(payload.get("content").asString()).isEqualTo("여기 너무 좋다ㅠㅠ"),
                () -> assertThat(payload.get("sender").get("memberId").asLong()).isEqualTo(host.getId()),
                () -> assertThat(payload.get("sender").get("nickname").asString()).isEqualTo("사자"),
                () -> assertThat(payload.get("sender").get("isHost").asBoolean()).isTrue(),
                () -> assertThat(payload.get("videoPositionSecond").asInt()).isBetween(120, 180)
        );
    }

    @Test
    @DisplayName("SEND한 채팅은 room-activity 토픽에 key=roomId, type=CHAT으로 발행된다")
    void sentChatIsPublishedWithRoomIdKey() {
        // when
        session.send("/pub/watching-rooms/" + roomId + "/chats", new SendChatRequest("여기 너무 좋다ㅠㅠ"));

        // then
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS))
                .until(() -> !keyRecorder.recordsOf(roomId).isEmpty());
        ConsumerRecord<String, RoomActivityMessage> record = keyRecorder.recordsOf(roomId).getFirst();

        assertAll(
                () -> assertThat(record.key()).isEqualTo(String.valueOf(roomId)),
                () -> assertThat(record.value().type()).isEqualTo(RoomActivityType.CHAT)
        );
    }

    @Test
    @DisplayName("내용이 공백뿐이면 보낸 사람의 오류 큐로 INVALID_CHAT_CONTENT를 받고, 저장되지 않으며 연결은 유지된다")
    void blankChatSendsErrorToSender() throws Exception {
        // given
        BlockingQueue<JsonNode> errors = subscribe(ERROR_DESTINATION);
        String destination = "/pub/watching-rooms/" + roomId + "/chats";

        // when
        session.send(destination, new SendChatRequest("   "));

        // then
        JsonNode error = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(error).as("개인 오류 큐로 오류가 도착해야 한다").isNotNull();

        assertAll(
                () -> assertThat(error.get("code").asString()).isEqualTo("INVALID_CHAT_CONTENT"),
                () -> assertThat(error.get("destination").asString()).isEqualTo(destination),
                () -> assertThat(session.isConnected()).isTrue(),
                () -> assertThat(chatRepository.count()).isZero()
        );
    }

    @Test
    @DisplayName("연결한 방이 아닌 방으로 보내면 NOT_ROOM_PARTICIPANT를 받고, 연결은 유지된다")
    void chatToOtherRoomIsRejected() throws Exception {
        // given
        BlockingQueue<JsonNode> errors = subscribe(ERROR_DESTINATION);
        String destination = "/pub/watching-rooms/" + (roomId + 1) + "/chats";

        // when
        session.send(destination, new SendChatRequest("안녕"));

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
    @DisplayName("같은 회원이 탭 두 개로 연결해 있어도 오류는 보낸 탭에만 전달된다")
    void errorIsSentOnlyToSenderTab() throws Exception {
        // given: 같은 회원이 두 번째 탭으로 같은 방에 연결한다
        StompSession otherTab = connect(issueTicket());
        BlockingQueue<JsonNode> senderErrors = subscribe(session, ERROR_DESTINATION);
        BlockingQueue<JsonNode> otherTabErrors = subscribe(otherTab, ERROR_DESTINATION);

        try {
            // when: 첫 번째 탭에서 공백 채팅을 보낸다
            session.send("/pub/watching-rooms/" + roomId + "/chats", new SendChatRequest("   "));

            // then
            assertThat(senderErrors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .as("보낸 탭에는 오류가 도착해야 한다").isNotNull();
            assertThat(otherTabErrors.poll(2, TimeUnit.SECONDS))
                    .as("다른 탭에는 오류가 가지 않아야 한다").isNull();
        } finally {
            otherTab.disconnect();
        }
    }

    @Test
    @DisplayName("본문을 요청 객체로 바꿀 수 없으면 INVALID_INPUT_VALUE를 받는다")
    void unreadablePayloadSendsInvalidInputValue() throws Exception {
        // given
        BlockingQueue<JsonNode> errors = subscribe(ERROR_DESTINATION);
        String destination = "/pub/watching-rooms/" + roomId + "/chats";

        // when: content 자리에 문자열 대신 객체를 보내 SendChatRequest로 바꿀 수 없게 한다
        session.send(destination, Map.of("content", Map.of("text", "안녕")));

        // then
        JsonNode error = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(error).as("개인 오류 큐로 오류가 도착해야 한다").isNotNull();

        assertAll(
                () -> assertThat(error.get("code").asString()).isEqualTo("INVALID_INPUT_VALUE"),
                () -> assertThat(error.get("destination").asString()).isEqualTo(destination),
                () -> assertThat(session.isConnected()).isTrue()
        );
    }

    private StompSession connect(String ticket) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("ticket", ticket);
        return stompClient.connectAsync(
                "ws://localhost:" + port + "/ws/watching-rooms",
                new WebSocketHttpHeaders(),
                connectHeaders,
                new StompSessionHandlerAdapter() {
                }
        ).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    // 참가 API로 좌석 예약 + ticket 발급. 같은 회원이 다시 호출하면 새 탭용 ticket이 나온다
    private String issueTicket() {
        return watchingRoomService
                .joinRoom(roomId, host.getId(), new JoinWatchingRoomRequest(null))
                .ticket();
    }

    private BlockingQueue<JsonNode> subscribe(String destination) {
        return subscribe(session, destination);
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
