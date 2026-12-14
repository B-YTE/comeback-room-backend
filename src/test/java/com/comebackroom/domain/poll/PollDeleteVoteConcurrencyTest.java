package com.comebackroom.domain.poll;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.poll.dto.request.VotePollRequest;
import com.comebackroom.domain.poll.entity.Poll;
import com.comebackroom.domain.poll.exception.PollErrorCode;
import com.comebackroom.domain.poll.repository.PollOptionRepository;
import com.comebackroom.domain.poll.repository.PollRepository;
import com.comebackroom.domain.poll.repository.PollVoteRepository;
import com.comebackroom.domain.poll.service.PollService;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "logging.level.org.hibernate.SQL=debug")
@Import(TestcontainersConfiguration.class)
@DisplayName("투표 삭제와 투표 참여 동시 실행 테스트")
public class PollDeleteVoteConcurrencyTest {

    private static final long TIMEOUT_SECONDS = 10;

    @Autowired private PollService pollService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private PollRepository pollRepository;
    @Autowired private PollOptionRepository pollOptionRepository;
    @Autowired private PollVoteRepository pollVoteRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;

    private TransactionTemplate transactionTemplate;
    private Member host;
    private Member voter;
    private Poll poll;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        host = memberRepository.save(
                Member.createLocalMember("host1223", "{bcrypt}encoded-password", "host@example.com"));
        voter = memberRepository.save(
                Member.createLocalMember("voter123", "{bcrypt}encoded-password", "voter@example.com"));
        WatchingRoom room = watchingRoomRepository.save(createRoom(host));
        roomParticipantRepository.save(RoomParticipant.builder().member(voter).room(room).build());
        poll = pollRepository.save(
                Poll.create(room, "삭제와 동시에 참여할 투표", List.of("A", "B"), LocalDateTime.now(clock), 10));
    }

    @AfterEach
    void tearDown() {
        pollVoteRepository.deleteAllInBatch();
        pollOptionRepository.deleteAllInBatch();
        pollRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("삭제가 먼저 진행 중이면, 동시에 들어온 투표 참여는 삭제가 끝난 뒤 404로 끝난다")
    void voteEndsWithNotFoundWhenDeleteIsInProgress() throws Exception {
        Long pollId = poll.getId();
        Long optionId = poll.getPollOptionList().get(0).getId();
        CountDownLatch deleteExecuted = new CountDownLatch(1);
        CountDownLatch allowDeleteCommit = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            // 1. 삭제를 실행하고 커밋 직전에 멈춘다
            Future<Throwable> deleteResult = executor.submit(() -> runCatching(() ->
                    transactionTemplate.executeWithoutResult(status -> {
                        pollService.deletePoll(pollId, host.getId());
                        deleteExecuted.countDown();
                        await(allowDeleteCommit);
                    })));
            await(deleteExecuted);

            // 2. 삭제가 커밋되기 전에 투표를 보낸다
            Future<Throwable> voteResult = executor.submit(() -> runCatching(() ->
                    pollService.votePoll(pollId, voter.getId(), new VotePollRequest(optionId))));

            // 3. 투표가 잠금을 기다리기 시작하면 삭제를 커밋한다
            awaitLockWaiting();
            allowDeleteCommit.countDown();

            assertThat(deleteResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();
            assertThat(voteResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(PollErrorCode.POLL_NOT_FOUND));
            assertThat(pollRepository.existsById(pollId)).isFalse();
            assertThat(pollVoteRepository.count()).isZero();
        } finally {
            allowDeleteCommit.countDown();
            shutdown(executor);
        }
    }

    @Test
    @DisplayName("투표 참여가 먼저 진행 중이면, 삭제는 기다렸다가 그 득표까지 함께 삭제한다")
    void deleteWaitsAndRemovesVoteWhenVoteIsInProgress() throws Exception {
        Long pollId = poll.getId();
        Long optionId = poll.getPollOptionList().get(0).getId();
        CountDownLatch voteExecuted = new CountDownLatch(1);
        CountDownLatch allowVoteCommit = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            // 1. 투표를 실행하고 커밋 직전에 멈춘다
            Future<Throwable> voteResult = executor.submit(() -> runCatching(() ->
                    transactionTemplate.executeWithoutResult(status -> {
                        pollService.votePoll(pollId, voter.getId(), new VotePollRequest(optionId));
                        voteExecuted.countDown();
                        await(allowVoteCommit);
                    })));
            await(voteExecuted);

            // 2. 투표가 커밋되기 전에 삭제를 보낸다
            Future<Throwable> deleteResult = executor.submit(() -> runCatching(() ->
                    pollService.deletePoll(pollId, host.getId())));

            // 3. 삭제가 잠금을 기다리기 시작하면 투표를 커밋한다
            awaitLockWaiting();
            allowVoteCommit.countDown();

            assertThat(voteResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();
            assertThat(deleteResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();
            assertThat(pollRepository.existsById(pollId)).isFalse();
            assertThat(pollOptionRepository.count()).isZero();
            assertThat(pollVoteRepository.count()).isZero();
        } finally {
            allowVoteCommit.countDown();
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

    private WatchingRoom createRoom(Member host) {
        return WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(LocalDateTime.now(clock).minusMinutes(1))
                .build();
    }
}
