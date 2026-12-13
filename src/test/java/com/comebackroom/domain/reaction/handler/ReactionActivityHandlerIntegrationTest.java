package com.comebackroom.domain.reaction.handler;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.reaction.dto.message.ReactionActivityPayload;
import com.comebackroom.domain.reaction.entity.Reaction;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest
@DisplayName("REACTION 처리기 저장, 중복 처리 (PostgreSQL)")
class ReactionActivityHandlerIntegrationTest {

    @Autowired
    private ReactionActivityHandler reactionActivityHandler;
    @Autowired
    private ReactionRepository reactionRepository;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private Clock clock;

    private Member member;
    private Long roomId;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        roomId = watchingRoomRepository.save(createRoom(member, LocalDateTime.now(clock).minusMinutes(2))).getId();
    }

    // 자식 테이블부터 지운다: reactions → watching_rooms → members
    @AfterEach
    void tearDown() {
        reactionRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("REACTION 메시지를 받으면 방, 회원, 종류, 재생 위치와 함께 저장한다")
    void saveReactionWithVideoPosition() {
        // given
        RoomActivityMessage message = reactionMessage(ReactionType.HEART, 138);

        // when
        reactionActivityHandler.handle(message);

        // then: 네이티브 SQL이 컬럼마다 맞는 값을 넣었는지 테이블에서 바로 읽어 확인한다
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT room_id, member_id, reaction_type, video_position_seconds, created_at
                FROM reactions
                WHERE message_id = ?
                """, message.messageId());

        assertAll(
                () -> assertThat(row.get("room_id")).isEqualTo(roomId),
                () -> assertThat(row.get("member_id")).isEqualTo(member.getId()),
                () -> assertThat(row.get("reaction_type")).isEqualTo("HEART"),
                () -> assertThat(row.get("video_position_seconds")).isEqualTo(138),
                () -> assertThat(row.get("created_at")).isNotNull()
        );
    }

    @Test
    @DisplayName("네이티브 SQL로 저장한 리액션은 JPA 엔티티로도 같은 값으로 읽힌다")
    void readSavedReactionAsEntity() {
        // given
        RoomActivityMessage message = reactionMessage(ReactionType.SURPRISED, 42);

        // when
        reactionActivityHandler.handle(message);

        // then: reaction_type을 enum 이름으로 넣었기 때문에 @Enumerated(STRING)이 그대로 읽을 수 있다
        Reaction saved = reactionRepository.findAll().stream()
                .filter(reaction -> reaction.getMessageId().equals(message.messageId()))
                .findFirst()
                .orElseThrow();

        assertAll(
                () -> assertThat(saved.getType()).isEqualTo(ReactionType.SURPRISED),
                () -> assertThat(saved.getVideoPositionSeconds()).isEqualTo(42),
                () -> assertThat(saved.getCreatedAt()).isNotNull()
        );
    }

    @Test
    @DisplayName("같은 메시지가 두 번 처리돼도 예외 없이 1개만 저장된다")
    void saveOnceWhenSameMessageDeliveredTwice() {
        // given
        RoomActivityMessage message = reactionMessage(ReactionType.HEART, 138);

        // when: Kafka 재전달을 흉내 낸다
        reactionActivityHandler.handle(message);

        // then
        assertThatCode(() -> reactionActivityHandler.handle(message)).doesNotThrowAnyException();
        assertThat(countOf(message.messageId())).isEqualTo(1);
    }

    @RepeatedTest(5)
    @DisplayName("같은 메시지가 두 스레드에서 동시에 처리돼도 예외 없이 1개만 저장된다")
    void saveOnceWhenSameMessageHandledConcurrently() throws Exception {
        RoomActivityMessage message = reactionMessage(ReactionType.FIRE, 200);
        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Throwable>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        reactionActivityHandler.handle(message);   // 스레드마다 트랜잭션이 따로 열린다
                        return null;
                    } catch (Throwable t) {
                        return t;
                    }
                }));
            }
            ready.await();
            start.countDown();

            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> future : futures) {
                Throwable error = future.get(10, TimeUnit.SECONDS);
                if (error != null) {
                    errors.add(error);
                }
            }

            assertThat(errors).isEmpty();
            assertThat(countOf(message.messageId())).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("messageId가 다르면 같은 회원의 같은 리액션도 각각 저장된다")
    void saveEachWhenMessageIdsDiffer() {
        // when: 같은 회원이 같은 장면에서 박수를 두 번 보냈다
        reactionActivityHandler.handle(reactionMessage(ReactionType.CLAP, 10));
        reactionActivityHandler.handle(reactionMessage(ReactionType.CLAP, 10));

        // then
        assertThat(countInRoom()).isEqualTo(2);
    }

    @Test
    @DisplayName("방이 없으면 FK 위반 예외를 던져 에러 핸들러의 재시도 대상이 된다")
    void throwWhenRoomMissing() {
        // given: 존재하지 않는 방 번호
        RoomActivityMessage message = RoomActivityMessage.of(roomId + 100_000, RoomActivityType.REACTION,
                new ReactionActivityPayload(member.getId(), ReactionType.HEART, 1).toMap());

        // when & then
        assertThatThrownBy(() -> reactionActivityHandler.handle(message))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(countOf(message.messageId())).isZero();
    }

    private RoomActivityMessage reactionMessage(ReactionType type, int videoPositionSeconds) {
        return RoomActivityMessage.of(roomId, RoomActivityType.REACTION,
                new ReactionActivityPayload(member.getId(), type, videoPositionSeconds).toMap());
    }

    // 같은 컨텍스트의 Kafka Consumer가 다른 테스트의 메시지를 저장할 수도 있어서, 전체 count() 대신 범위를 좁혀 센다
    private long countOf(String messageId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reactions WHERE message_id = ?", Long.class, messageId);
    }

    private long countInRoom() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reactions WHERE room_id = ?", Long.class, roomId);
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