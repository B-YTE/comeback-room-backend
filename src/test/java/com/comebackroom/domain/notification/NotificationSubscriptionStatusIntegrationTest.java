package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.entity.NotificationSubscription;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("알림 신청 여부 조회 통합 테스트")
public class NotificationSubscriptionStatusIntegrationTest {

    private static final String GET_SUBSCRIBE_URL =
            "/api/v1/watching-rooms/{roomId}/notification-subscription";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private NotificationSubscriptionRepository notificationSubscriptionRepository;
    @Autowired private Clock clock;

    private Member host;
    private Member subscriber;
    private Member otherMember;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        subscriber = memberRepository.save(
                Member.createLocalMember("subscriber1", "{bcrypt}encoded-password", "subscriber@example.com"));
        otherMember = memberRepository.save(
                Member.createLocalMember("other1234", "{bcrypt}encoded-password", "other@example.com"));
    }

    @AfterEach
    void tearDown() {
        notificationSubscriptionRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("알림 신청 전에는 false, 신청 후에는 true를 반환한다")
    void subscribedChangesAfterSubscription() throws Exception {
        // given
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1));

        // when & then
        performGetStatus(room.getId(), subscriber)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIPTION_STATUS_RETRIEVED"))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.subscribed").value(false));

        // given
        saveSubscription(room, subscriber);

        // when & then
        performGetStatus(room.getId(), subscriber)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.subscribed").value(true));
    }

    @Test
    @DisplayName("다른 회원의 신청은 내 조회 결과에 영향을 주지 않는다")
    void notAffectedByOtherMemberSubscription() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1));
        saveSubscription(room, otherMember);

        performGetStatus(room.getId(), subscriber)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIPTION_STATUS_RETRIEVED"))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.subscribed").value(false));

        performGetStatus(room.getId(), otherMember)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIPTION_STATUS_RETRIEVED"))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.subscribed").value(true));
    }

    @Test
    @DisplayName("알림 신청 기간이 지난 시청방도 신청 여부를 조회할 수 있다")
    void getStatusAfterSubscriptionClosed() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusMinutes(10));
        saveSubscription(room, subscriber);

        performGetStatus(room.getId(), subscriber)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_SUBSCRIPTION_STATUS_RETRIEVED"))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.subscribed").value(true));
    }

    @Test
    @DisplayName("없는 시청방은 404를 반환한다")
    void failWhenRoomNotFound() throws Exception {
        performGetStatus(999_999L, subscriber)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("존재하지 않는 시청방입니다."));
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401을 반환한다")
    void failWithoutToken() throws Exception {
        WatchingRoom room = saveRoomStartingAt(now.plusHours(1));

        mockMvc.perform(get(GET_SUBSCRIBE_URL, room.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));
    }

    @Test
    @DisplayName("roomId가 숫자가 아니면 400을 반환한다")
    void failWhenRoomIdNotNumber() throws Exception {
        mockMvc.perform(get(GET_SUBSCRIBE_URL, "abc")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(subscriber)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.message").value("잘못된 입력값입니다."));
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

    private NotificationSubscription saveSubscription(WatchingRoom room, Member member) {
        return notificationSubscriptionRepository.save(
                NotificationSubscription.builder()
                        .room(room)
                        .member(member)
                        .build());
    }

    private ResultActions performGetStatus(Long roomId, Member member) throws Exception {
        return mockMvc.perform(get(GET_SUBSCRIBE_URL, roomId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken(member)));
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }
}
