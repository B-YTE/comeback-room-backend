package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.youtube.VideoInfo;
import com.comebackroom.global.config.JpaConfig;
import com.comebackroom.global.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@Import({TestcontainersConfiguration.class, JpaConfig.class, WatchingRoomCreator.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class WatchingRoomCreatorTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 21, 0);

    private static final Duration MIN_LOCK_WAIT = Duration.ofSeconds(2);

    @MockitoBean
    private WatchingRoomTagService watchingRoomTagService;

    @Autowired
    private WatchingRoomCreator creator;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Member host;

    @BeforeEach
    void setUp() {
        host = memberRepository.save(
                Member.createLocalMember("userA", "encoded-password", "userA@test.com"));
    }

    @AfterEach
    void tearDown() {
        executor.close();
        watchingRoomRepository.deleteAll();
        memberRepository.deleteAll();
    }

    @Test
    @DisplayName("동시 요청 시 호스트의 방은 최대 10개까지만 생성된다")
    void concurrentRequestsFromSameHost_neverExceedRoomLimit() {
        // given
        givenRooms(9);
        VideoInfo video = givenVideo();

        // when
        Future<CreatedWatchingRoom> eleventh = transactionTemplate.execute(status -> {
            creator.createWithTags(host.getId(), givenRequest(NOW.plusDays(10)), video, NOW);
            Future<CreatedWatchingRoom> pending = executor.submit(
                    () -> creator.createWithTags(host.getId(), givenRequest(NOW.plusDays(11)), video, NOW));
            awaitRequestBlocked();
            return pending;
        });

        // then
        assertThatThrownBy(() -> eleventh.get(5, TimeUnit.SECONDS))
                .cause()
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_LIMIT_EXCEEDED));
        assertThat(watchingRoomRepository.count()).isEqualTo(10);
    }

    @Test
    @DisplayName("잠금 획득에 실패하면 방 생성에 실패한다")
    void lockNotAcquired_throwsAndCreatesNoRoom() {
        // given
        VideoInfo video = givenVideo();

        // when & then
        transactionTemplate.executeWithoutResult(status -> {
            memberRepository.findWithLockByIdAndWithdrawnAtIsNull(host.getId());
            Future<CreatedWatchingRoom> request = executor.submit(
                    () -> creator.createWithTags(host.getId(), givenRequest(NOW.plusDays(1)), video, NOW));
            awaitRequestBlocked();
            long blockedAt = System.nanoTime();

            assertThatThrownBy(() -> request.get(10, TimeUnit.SECONDS))
                    .cause()
                    .isInstanceOf(PessimisticLockingFailureException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - blockedAt)).isGreaterThan(MIN_LOCK_WAIT);
        });
        assertThat(watchingRoomRepository.count()).isZero();
    }

    // === given ===

    private void givenRooms(int count) {
        for (int day = 1; day <= count; day++) {
            watchingRoomRepository.save(WatchingRoom.builder()
                    .host(host)
                    .title("IVE 컴백 무대 같이 보기")
                    .videoUrl("https://www.youtube.com/watch?v=abcdefghijk")
                    .videoTitle("IVE 'XOXZ' M/V")
                    .videoThumbnailUrl("https://img.youtube.com/vi/abcdefghijk/hqdefault.jpg")
                    .videoDurationSeconds(3600)
                    .maxParticipants(100)
                    .isPublic(true)
                    .startAt(NOW.plusDays(day))
                    .build());
        }
    }

    private CreateWatchingRoomRequest givenRequest(LocalDateTime startAt) {
        return new CreateWatchingRoomRequest("IVE 컴백 무대 같이 보기",
                "https://www.youtube.com/watch?v=abcdefghijk", true, null, 100, startAt, null);
    }

    private VideoInfo givenVideo() {
        VideoInfo video = mock(VideoInfo.class);
        given(video.title()).willReturn("IVE 'XOXZ' M/V");
        given(video.thumbnailUrl()).willReturn("https://img.youtube.com/vi/abcdefghijk/hqdefault.jpg");
        given(video.durationSeconds()).willReturn(3600);
        return video;
    }

    // === helper ===

    private void awaitRequestBlocked() {
        await().atMost(Duration.ofSeconds(2)).until(() -> jdbcTemplate.queryForObject(
                "select exists (select 1 from pg_locks where locktype = 'transactionid' and not granted)",
                Boolean.class));
    }
}
