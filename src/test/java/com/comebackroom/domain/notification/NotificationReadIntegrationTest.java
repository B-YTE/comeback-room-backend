package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.HttpHeaders;

import java.time.Clock;
import java.time.LocalDateTime;

import static com.comebackroom.domain.notification.enums.NotificationType.WAITING_ROOM_OPENED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.SQL=debug"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("알림 읽음 및 모두 읽음 통합 테스트")
public class NotificationReadIntegrationTest {

    private static final String READ_URL = "/api/v1/notifications/{notificationId}/read";
    private static final String READ_ALL_URL = "/api/v1/notifications/read-all";

    @Autowired
    private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Clock clock;

    private Member member;
    private Member otherMember;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        member = memberRepository.save(
                Member.createLocalMember("member123", "{bcrypt}encoded-password", "member@example.com"));
        otherMember = memberRepository.save(
                Member.createLocalMember("other123", "{bcrypt}encoded-password", "other@example.com"));
    }

    @AfterEach
    void tearDown() {
        notificationRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("내 알림을 읽음 처리하면 200과 isRead true를 반환하고 DB에 반영한다")
    void readNotification() throws Exception {
        // given
        Notification notification = saveNotification(member, null, "알림1");

        // when & then
        mockMvc.perform(patch(READ_URL, notification.getId())
                    .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("NOTIFICATION_READ"))
                .andExpect(jsonPath("$.data.notificationId").value(notification.getId()))
                .andExpect(jsonPath("$.data.isRead").value(true));

        // then
        Notification saved = notificationRepository.findById(notification.getId()).orElseThrow();
        assertThat(saved.getIsRead()).isTrue();
    }

    @Test
    @DisplayName("이미 읽은 알림을 다시 읽음 처리해도 200이고 isRead는 true로 유지된다")
    void readAlreadyReadNotification() throws Exception {
        // given
        Notification notification = saveNotification(member, null, "알림1");
        setRead(notification.getId());

        // when & then
        mockMvc.perform(patch(READ_URL, notification.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("NOTIFICATION_READ"))
                .andExpect(jsonPath("$.data.notificationId").value(notification.getId()))
                .andExpect(jsonPath("$.data.isRead").value(true));

        // then
        assertThat(isRead(notification.getId())).isTrue();
    }

    @Test
    @DisplayName("다른 회원의 알림이면 404이고 읽음 처리되지 않는다")
    void failWhenOtherMembersNotification() throws Exception {
        // given
        Notification notification = saveNotification(otherMember, null, "다른 사람의 알림");

        // when & then
        mockMvc.perform(patch(READ_URL, notification.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));

        assertThat(isRead(notification.getId())).isFalse();
    }

    @Test
    @DisplayName("존재하지 않는 알림이면 404 NOTIFICATION_NOT_FOUND를 반환한다")
    void failWhenNotificationNotFound() throws Exception {
        mockMvc.perform(patch(READ_URL, 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("생성 후 30일이 지난 알림이면 404를 반환한다")
    void failWhenNotificationExpired() throws Exception {
        // given
        Notification old = saveNotification(member, null, "오래된 알림");
        setCreatedAt(old.getId(), now.minusDays(31));

        // when & then
        mockMvc.perform(patch(READ_URL, old.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));

        // then
        assertThat(isRead(old.getId())).isFalse();
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401 UNAUTHORIZED를 반환한다")
    void failToReadWithoutToken() throws Exception {
        mockMvc.perform(patch(READ_URL, 1L))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));
    }

    /**
     * 알림 모두 읽음 테스트
    * */

    @Test
    @DisplayName("내 안 읽은 알림만 읽음 처리하고 updatedCount를 반환한다")
    void readAllNotifications() throws Exception {
        // given
        Notification unread1 = saveNotification(member, null, "안 읽은 알림1");
        Notification unread2 = saveNotification(member, null, "안 읽은 알림2");
        Notification alreadyRead = saveNotification(member, null, "이미 읽은 알림");
        setRead(alreadyRead.getId());
        Notification othersUnread = saveNotification(otherMember, null, "다른 회원의 알림");

        // when & then
        mockMvc.perform(patch(READ_ALL_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("ALL_NOTIFICATIONS_READ"))
                .andExpect(jsonPath("$.data.updatedCount").value(2));

        // then
        assertThat(isRead(unread1.getId())).isTrue();
        assertThat(isRead(unread2.getId())).isTrue();
        assertThat(isRead(othersUnread.getId())).isFalse();
    }

    @Test
    @DisplayName("인증 회원의 알림 100개 읽음 처리는 SQL 2개로 처리한다")
    void readAllWithTwoQueries() throws Exception {
        // given
        for (int i = 1; i <= 100; i++) {
            saveNotification(member, null, "알림" + i);
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        // when & then
        mockMvc.perform(patch(READ_ALL_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("ALL_NOTIFICATIONS_READ"))
                .andExpect(jsonPath("$.data.updatedCount").value(100));

        // 인증 회원 상태 확인 1 + 읽음 상태 일괄 변경 1
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("읽지 않은 알림이 없으면 updatedCount 0으로 200을 반환한다")
    void readAllWhenNothingToRead() throws Exception {
        // given
        Notification notification = saveNotification(member, null, "알림1");
        setRead(notification.getId());

        // when & then
        mockMvc.perform(patch(READ_ALL_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("ALL_NOTIFICATIONS_READ"))
                .andExpect(jsonPath("$.data.updatedCount").value(0));
    }

    @Test
    @DisplayName("생성 후 30일이 지난 알림은 모두 읽음 대상에서 제외한다")
    void readAllExcludesExpired() throws Exception {
        // given
        Notification old = saveNotification(member, null, "오래된 알림");
        Notification recent = saveNotification(member, null, "최근 알림");
        setCreatedAt(old.getId(), now.minusDays(31));

        // when & then
        mockMvc.perform(patch(READ_ALL_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("ALL_NOTIFICATIONS_READ"))
                .andExpect(jsonPath("$.data.updatedCount").value(1));

        // then
        assertThat(isRead(recent.getId())).isTrue();
        assertThat(isRead(old.getId())).isFalse();
    }

    @Test
    @DisplayName("토큰이 유효하지 않으면 401 UNAUTHORIZED를 반환한다")
    void failToReadAllWithInvalidToken() throws Exception {
        mockMvc.perform(patch(READ_ALL_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));
    }

    private void setCreatedAt(Long notificationId, LocalDateTime createdAt) {
        jdbcTemplate.update(
                "UPDATE notifications SET created_at = ? WHERE id = ?",
                createdAt, notificationId);
    }

    private Notification saveNotification(Member owner, WatchingRoom room, String title) {
        return notificationRepository.save(Notification.builder()
                .member(owner)
                .room(room)
                .type(WAITING_ROOM_OPENED)
                .title(title)
                .content(title + " 내용")
                .videoTitle(room != null ? room.getVideoTitle() : null)
                .videoThumbnailUrl(room != null ? room.getVideoThumbnailUrl() : null)
                .build());
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    private void setRead(Long notificationId) {
        jdbcTemplate.update(
                "UPDATE notifications SET is_read = true WHERE id = ?",
                notificationId);
    }

    private boolean isRead(Long notificationId) {
        return notificationRepository.findById(notificationId).orElseThrow().getIsRead();
    }
}
