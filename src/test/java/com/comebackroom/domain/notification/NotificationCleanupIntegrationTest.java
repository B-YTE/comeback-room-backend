package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.notification.service.NotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.LocalDateTime;

import static com.comebackroom.domain.notification.enums.NotificationType.WAITING_ROOM_OPENED;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("30일 지난 알림 삭제 통합 테스트")
public class NotificationCleanupIntegrationTest {

    @Autowired private NotificationService notificationService;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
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
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("생성 후 30일이 지난 알림만 삭제하고 30일 이내 알림은 남긴다")
    void deleteOnlyExpiredNotifications() {
        // given
        Notification expired = saveNotification(member, "31일 전 알림");
        Notification othersExpired = saveNotification(otherMember, "다른 회원의 31일 전 알림");
        Notification recent = saveNotification(member, "29일 전 알림");
        setCreatedAt(expired.getId(), now.minusDays(31));
        setCreatedAt(othersExpired.getId(), now.minusDays(31));
        setCreatedAt(recent.getId(), now.minusDays(29));

        // when
        int deletedCount = notificationService.deleteExpiredNotifications();

        // then
        assertThat(deletedCount).isEqualTo(2);
        assertThat(notificationRepository.existsById(expired.getId())).isFalse();
        assertThat(notificationRepository.existsById(othersExpired.getId())).isFalse();
        assertThat(notificationRepository.existsById(recent.getId())).isTrue();
    }

    @Test
    @DisplayName("30일 지난 알림이 없으면 아무것도 삭제하지 않고 0을 반환한다")
    void deleteNothingWhenNoExpired() {
        // given
        Notification old = saveNotification(member, "29일 전 알림");
        Notification justNow = saveNotification(member, "방금 만든 알림");
        setCreatedAt(old.getId(), now.minusDays(29));

        // when
        int deletedCount = notificationService.deleteExpiredNotifications();

        // then
        assertThat(deletedCount).isEqualTo(0);
        assertThat(notificationRepository.existsById(old.getId())).isTrue();
        assertThat(notificationRepository.existsById(justNow.getId())).isTrue();
    }

    private Notification saveNotification(Member owner, String title) {
        return notificationRepository.save(Notification.builder()
                .member(owner)
                .type(WAITING_ROOM_OPENED)
                .title(title)
                .content(title + " 내용")
                .build());
    }

    private void setCreatedAt(Long notificationId, LocalDateTime createdAt) {
        jdbcTemplate.update(
                "UPDATE notifications SET created_at = ? WHERE id = ?",
                createdAt, notificationId);
    }
}
