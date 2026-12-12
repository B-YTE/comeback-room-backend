package com.comebackroom.domain.chat;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.dto.message.ChatActivityPayload;
import com.comebackroom.domain.chat.handler.ChatActivityHandler;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.service.WatchingRoomService;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.message.RoomMessageType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// ChatActivityHandlerIntegrationTest와 설정(@Import, @MockitoBean)이 같아서 Spring 컨텍스트를 재사용한다
@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest
@DisplayName("채팅 저장과 시청방 삭제 동시 실행 테스트")
class ChatRoomDeleteConcurrencyTest {

    private static final long TIMEOUT_SECONDS = 10;

    @Autowired private ChatActivityHandler chatActivityHandler;
    @Autowired private WatchingRoomService watchingRoomService;
    @Autowired private ChatRepository chatRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;

    @MockitoBean
    private RoomMessageSender roomMessageSender;

    private TransactionTemplate transactionTemplate;
    private Member host;
    private Long roomId;
    private RoomActivityMessage chatMessage;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        profileRepository.save(Profile.builder().member(host).nickname("사자").build());
        // 시작 10분 전 = 대기방이 열린 상태: 삭제할 수 있고(SCHEDULED) 채팅도 오갈 수 있다
        roomId = watchingRoomRepository.save(
                createRoom(host, LocalDateTime.now(clock).plusMinutes(10))).getId();
        chatMessage = RoomActivityMessage.of(roomId, RoomActivityType.CHAT,
                new ChatActivityPayload(host.getId(), "곧 시작한다!", 0).toMap());
    }

    @AfterEach
    void tearDown() {
        chatRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        profileRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("채팅 저장이 먼저 진행 중이면, 삭제는 기다렸다가 방금 커밋된 채팅까지 함께 삭제한다")
    void deleteWaitsAndRemovesChatWhenChatIsInProgress() throws Exception {
        CountDownLatch chatExecuted = new CountDownLatch(1);
        CountDownLatch allowChatCommit = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            // 1. 채팅을 저장하고 커밋 직전에 멈춘다 (handle의 @Transactional은 바깥 트랜잭션에 합류한다)
            Future<Throwable> chatResult = executor.submit(() -> runCatching(() ->
                    transactionTemplate.executeWithoutResult(status -> {
                        chatActivityHandler.handle(chatMessage);
                        chatExecuted.countDown();
                        await(allowChatCommit);
                    })));
            await(chatExecuted);

            // 2. 채팅이 커밋되기 전에 방을 삭제한다
            Future<Throwable> deleteResult = executor.submit(() -> runCatching(() ->
                    watchingRoomService.deleteRoom(host.getId(), roomId)));

            // 3. 삭제가 방 행의 잠금을 기다리기 시작하면 채팅을 커밋한다
            awaitLockWaiting();
            allowChatCommit.countDown();

            assertThat(chatResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();
            assertThat(deleteResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();  // V17 전에는 fk_chats_room 위반
            assertThat(watchingRoomRepository.existsById(roomId)).isFalse();
            assertThat(chatRepository.count()).isZero();   // 방금 커밋된 채팅도 CASCADE로 삭제
            // 채팅은 일단 커밋됐으므로 방송은 1번 나갔다
            verify(roomMessageSender).sendToRoom(eq(RoomMessageType.CHAT_MESSAGE), eq(roomId), any());
        } finally {
            allowChatCommit.countDown();
            shutdown(executor);
        }
    }

    @Test
    @DisplayName("삭제가 먼저 진행 중이면, 채팅 저장은 FK 위반으로 실패하고 재시도하면 방이 없어 건너뛴다")
    void chatSkippedOnRetryWhenDeleteIsInProgress() throws Exception {
        CountDownLatch deleteExecuted = new CountDownLatch(1);
        CountDownLatch allowDeleteCommit = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            // 1. 삭제를 실행하고 커밋 직전에 멈춘다
            Future<Throwable> deleteResult = executor.submit(() -> runCatching(() ->
                    transactionTemplate.executeWithoutResult(status -> {
                        watchingRoomService.deleteRoom(host.getId(), roomId);
                        entityManager.flush();   // JPA는 DELETE를 커밋 때 보내므로, 지금 실행시켜 방 행을 잠근다
                        deleteExecuted.countDown();
                        await(allowDeleteCommit);
                    })));
            await(deleteExecuted);

            // 2. 삭제가 커밋되기 전에 채팅을 처리한다
            Future<Throwable> chatResult = executor.submit(() -> runCatching(() ->
                    chatActivityHandler.handle(chatMessage)));

            // 3. 채팅 INSERT의 FK 검사가 잠금을 기다리기 시작하면 삭제를 커밋한다
            awaitLockWaiting();
            allowDeleteCommit.countDown();

            assertThat(deleteResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();
            assertThat(chatResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasStackTraceContaining("fk_chats_room");

            // 4. Kafka 재시도를 흉내 낸다: 같은 메시지를 다시 처리하면 방이 없어 건너뛴다
            assertThatCode(() -> chatActivityHandler.handle(chatMessage)).doesNotThrowAnyException();
            assertThat(chatRepository.count()).isZero();
            verify(roomMessageSender, never()).sendToRoom(eq(RoomMessageType.CHAT_MESSAGE), eq(roomId), any());
        } finally {
            allowDeleteCommit.countDown();
            shutdown(executor);
        }
    }

    // 다른 접속이 잠금을 기다리는 상태가 될 때까지 확인한다 (최대 5초)
    private void awaitLockWaiting() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < deadline) {
            Long waiting = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock'
                    """, Long.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("다른 트랜잭션이 잠금을 기다리는 상태가 되지 않았습니다.");
    }

    private static Throwable runCatching(Runnable action) {
        try {
            action.run();
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("대기 시간이 초과되었습니다.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void shutdown(ExecutorService executor) throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS);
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