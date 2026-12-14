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
import com.comebackroom.global.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("투표 참여 동시성 테스트")
public class PollVoteConcurrencyTest {

    private static final int THREAD_COUNT = 10;

    @Autowired private PollService pollService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private PollRepository pollRepository;
    @Autowired private PollOptionRepository pollOptionRepository;
    @Autowired private PollVoteRepository pollVoteRepository;
    @Autowired private Clock clock;

    private Member voter;
    private Poll poll;

    @BeforeEach
    void setUp() {
        Member host = memberRepository.save(
                Member.createLocalMember("host123", "{bcrypt}encoded-password", "host@example.com"));
        voter = memberRepository.save(
                Member.createLocalMember("voter123", "{bcrypt}encoded-password", "voter@example.com"));
        WatchingRoom room = watchingRoomRepository.save(createRoom(host));
        roomParticipantRepository.save(RoomParticipant.builder().member(voter).room(room).build());
        poll = pollRepository.save(
                Poll.create(room, "최애 파트는?", List.of("인트로", "후렴"), LocalDateTime.now(clock), 10));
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
    @DisplayName("같은 회원이 동시에 10번 투표해도 득표는 1개만 저장된다")
    void voteConcurrentlyBySameMember() throws Exception {
        VotePollRequest request = new VotePollRequest(poll.getPollOptionList().get(0).getId());

        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch ready = new CountDownLatch(THREAD_COUNT);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> futures = new ArrayList<>();

        for (int i = 0; i < THREAD_COUNT; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    pollService.votePoll(poll.getId(), voter.getId(), request);
                    return null;
                } catch (BusinessException e) {
                    return e.getErrorCode();
                }
            }));
        }
        ready.await();
        start.countDown();

        int success = 0;
        int alreadyVoted = 0;
        for (Future<ErrorCode> future : futures) {
            ErrorCode errorCode = future.get(10, TimeUnit.SECONDS);
            if (errorCode == null) {
                success++;
            } else if (errorCode == PollErrorCode.POLL_ALREADY_VOTED) {
                alreadyVoted++;
            }
        }
        executor.shutdown();

        assertThat(pollVoteRepository.count()).isEqualTo(1);
        assertThat(success).isEqualTo(1);
        assertThat(alreadyVoted).isEqualTo(THREAD_COUNT - 1);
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
