package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("알림 신청 통합 테스트")
public class NotificationSubscribeIntegrationTest {

    private static final String SUBSCRIBE_URL =
            "/api/v1/watching-rooms/{roomId}/notification-subscription";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private NotificationSubscriptionRepository notificationSubscriptionRepository;
    @Autowired private Clock clock;

    private Member host;
    private Member subscriber;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        subscriber = memberRepository.save(
                Member.createLocalMember("subscriber1", "{bcrypt}encoded-password", "subscriber@example.com"));
    }

    @AfterEach
    void tearDown() {
        notificationSubscriptionRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("입장 가능 시각 전이면 201을 반환하고 신청을 저장한다")
    void subscribe() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1));

        performSubscribe(room.getId(), subscriber)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIBED"))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.subscribed").value(true));

        assertThat(notificationSubscriptionRepository
                .existsByRoomIdAndMemberId(room.getId(), subscriber.getId())).isTrue();
    }

    @Test
    @DisplayName("비공개 시청방도 입장 코드 없이 알림을 신청할 수 있다")
    void subscribePrivateRoomWithoutCode() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1), false);

        performSubscribe(room.getId(), subscriber)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIBED"));

        assertThat(notificationSubscriptionRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("대기방이 이미 열린 시청방은 409를 반환하고 신청을 저장하지 않는다")
    void failWhenSubscriptionClosed() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusMinutes(10));

        performSubscribe(room.getId(), subscriber)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIPTION_CLOSED"))
                .andExpect(jsonPath("$.message").value("알림 신청 기간이 지난 시청방입니다."));

        assertThat(notificationSubscriptionRepository.count()).isZero();
    }

    @Test
    @DisplayName("이미 알림 신청한 시청방은 409를 반환하고 신청을 추가로 저장하지 않는다")
    void failWhenDuplicateNotificationSubscribed() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1));

        performSubscribe(room.getId(), subscriber)
                .andExpect(status().isCreated());

        performSubscribe(room.getId(), subscriber)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_ALREADY_SUBSCRIBED"))
                .andExpect(jsonPath("$.message").value("이미 알림 신청한 시청방입니다."));

        assertThat(notificationSubscriptionRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("없는 시청방은 404를 반환하고 신청을 저장하지 않는다")
    void failWhenRoomNotFound() throws Exception {
        performSubscribe(999_999L, subscriber)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("존재하지 않는 시청방입니다."));

        assertThat(notificationSubscriptionRepository.count()).isZero();
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401을 반환하고 신청을 저장하지 않는다")
    void failWithoutToken() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1));

        mockMvc.perform(post(SUBSCRIBE_URL, room.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));

        assertThat(notificationSubscriptionRepository.count()).isZero();
    }

    @Test
    @DisplayName("roomId가 숫자가 아니면 400을 반환하고 신청을 저장하지 않는다")
    void failWhenRoomIdNotNumber() throws Exception {
        mockMvc.perform(post(SUBSCRIBE_URL, "abc")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(subscriber)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.message").value("잘못된 입력값입니다."));

        assertThat(notificationSubscriptionRepository.count()).isZero();
    }

    private WatchingRoom saveRoomStartingAt(LocalDateTime startAt) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build());
    }

    private WatchingRoom saveRoomStartingAt(LocalDateTime startAt, boolean isPublic) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030")
                .startAt(startAt)
                .build());
    }

    private ResultActions performSubscribe(Long roomId, Member member) throws Exception {
        return mockMvc.perform(post(SUBSCRIBE_URL, roomId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken(member)));
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }
}
