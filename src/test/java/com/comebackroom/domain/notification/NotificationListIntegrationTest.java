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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDateTime;

import static com.comebackroom.domain.notification.enums.NotificationType.WAITING_ROOM_OPENED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.SQL=debug"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("알림 목록 조회 통합 테스트")
class NotificationListIntegrationTest {

    private static final String GET_NOTIFICATIONS_URL = "/api/v1/notifications";

    @Autowired private MockMvc mockMvc;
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
        // FK 반대 순서로 지운다: 알림 → 시청방 → 회원
        notificationRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("내 알림만 조회하고 다른 회원의 알림은 보이지 않는다")
    void returnsOnlyMyNotifications() throws Exception {
        // given
        saveNotification(member, null, "내 알림1");
        saveNotification(member, null, "내 알림2");
        saveNotification(otherMember, null, "다른 사람 알림");

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_LIST_RETRIEVED"))
                .andExpect(jsonPath("$.data.notifications.length()").value(2))
                .andExpect(jsonPath("$.data.notifications[*].title")
                        .value(containsInAnyOrder("내 알림1", "내 알림2")))
                .andExpect(jsonPath("$.data.unreadCount").value(2));
    }

    @Test
    @DisplayName("알림 필드를 명세 이름으로 반환한다")
    void returnsNotificationFieldsWithSpecNames() throws Exception {
        // given
        WatchingRoom room = watchingRoomRepository.save(createRoom(otherMember, true));
        Notification notification = saveNotification(member, room, "대기방 오픈");

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications[0].notificationId").value(notification.getId()))
                .andExpect(jsonPath("$.data.notifications[0].type").value(WAITING_ROOM_OPENED.name()))
                .andExpect(jsonPath("$.data.notifications[0].title").value("대기방 오픈"))
                .andExpect(jsonPath("$.data.notifications[0].content").value("대기방 오픈 내용"))
                .andExpect(jsonPath("$.data.notifications[0].roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.notifications[0].videoTitle").value(room.getVideoTitle()))
                .andExpect(jsonPath("$.data.notifications[0].thumbnailUrl").value(room.getVideoThumbnailUrl()))
                .andExpect(jsonPath("$.data.notifications[0].isRead").value(false))
                .andExpect(jsonPath("$.data.notifications[0].createdAt").exists());
    }

    @Test
    @DisplayName("생성 시각 내림차순으로, 같으면 notificationId 내림차순으로 정렬한다")
    void sortsByCreatedAtDescThenIdDesc() throws Exception {
        // given
        LocalDateTime sameTime = now.minusHours(1);

        Notification oldest = saveNotification(member, null, "가장 오래된 알림");
        Notification sameTimeFirst = saveNotification(member, null, "같은 시각 먼저 저장");
        Notification sameTimeSecond = saveNotification(member, null, "같은 시각 나중 저장");
        Notification latest = saveNotification(member, null, "가장 최신 알림");

        setCreatedAt(oldest.getId(), now.minusHours(3));
        setCreatedAt(sameTimeFirst.getId(), sameTime);
        setCreatedAt(sameTimeSecond.getId(), sameTime);
        setCreatedAt(latest.getId(), now.minusMinutes(10));

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications[*].title").value(contains(
                        "가장 최신 알림",
                        "같은 시각 나중 저장",
                        "같은 시각 먼저 저장",
                        "가장 오래된 알림"
                )));
    }

    @Test
    @DisplayName("unreadCount는 현재 페이지가 아니라 전체 알림 기준이다")
    void countsUnreadAcrossAllPages() throws Exception {
        // given: 3개 저장, 그중 1개 읽음 처리
        Notification first = saveNotification(member, null, "알림1");
        saveNotification(member, null, "알림2");
        saveNotification(member, null, "알림3");
        markAsRead(first.getId());

        // when & then: 한 페이지에 1개만 보이게
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications.length()").value(1))
                .andExpect(jsonPath("$.data.unreadCount").value(2));
    }

    @Test
    @DisplayName("알림 7개를 size 5로 조회하면 1페이지는 2개, totalPages 2, hasNext false다")
    void calculatesPagingInfo() throws Exception {
        // given
        for (int i = 1; i <= 7; i++) {
            saveNotification(member, null, "알림" + i);
        }

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .param("page", "1")
                        .param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications.length()").value(2))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(5))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    @DisplayName("생성 후 30일이 지난 알림은 목록과 개수에서 제외한다")
    void excludesNotificationsOlderThan30Days() throws Exception {
        // given
        Notification old = saveNotification(member, null, "오래된 알림");
        saveNotification(member, null, "최근 알림");
        setCreatedAt(old.getId(), now.minusDays(31));

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications.length()").value(1))
                .andExpect(jsonPath("$.data.notifications[0].title").value("최근 알림"))
                .andExpect(jsonPath("$.data.unreadCount").value(1));
    }

    @Test
    @DisplayName("알림이 없으면 빈 배열과 0을 반환한다")
    void returnsEmptyWhenNoNotifications() throws Exception {
        // given: 알림을 저장하지 않음

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications").isEmpty())
                .andExpect(jsonPath("$.data.unreadCount").value(0))
                .andExpect(jsonPath("$.data.totalPages").value(0))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    @DisplayName("page와 size를 생략하면 기본값 0과 5를 적용한다")
    void appliesDefaultPageAndSize() throws Exception {
        // given: 기본 size(5)보다 1개 많이 저장
        for (int i = 1; i <= 6; i++) {
            saveNotification(member, null, "알림" + i);
        }

        // when & then
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(5))
                .andExpect(jsonPath("$.data.notifications.length()").value(5));
    }

    @Test
    @DisplayName("인증 회원의 알림 목록 조회는 SQL 3개로 처리한다")
    void executesThreeQueries() throws Exception {
        // given
        WatchingRoom room = watchingRoomRepository.save(createRoom(otherMember, true));
        for (int i = 1; i <= 7; i++) {
            saveNotification(member, room, "알림" + i);
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        // when
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .param("page", "0")
                        .param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications.length()").value(5))
                .andExpect(jsonPath("$.data.notifications[0].roomId").value(room.getId()));

        // then: 인증 회원 상태 확인 1 + 개수 조회 1 + 목록 조회 1
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("범위를 벗어난 page를 요청하면 SQL 2개를 실행하고 빈 배열을 반환한다")
    void executesTwoQueriesWhenPageOutOfRange() throws Exception {
        // given
        for (int i = 1; i <= 3; i++) {
            saveNotification(member, null, "알림" + i);
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        // when
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .param("page", "5")
                        .param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notifications").isEmpty());

        // then: 인증 회원 상태 확인 1 + 개수 조회 1
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("page가 음수면 400을 반환한다")
    void failWhenPageIsNegative() throws Exception {
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .param("page", "-1")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.message").value("잘못된 입력값입니다."));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 51})
    @DisplayName("size가 1 미만이거나 50을 초과하면 400을 반환한다")
    void failWhenSizeOutOfRange(int size) throws Exception {
        mockMvc.perform(get(GET_NOTIFICATIONS_URL)
                        .param("size", String.valueOf(size))
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.message").value("잘못된 입력값입니다."));
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401을 반환한다")
    void failWithoutToken() throws Exception {
        mockMvc.perform(get(GET_NOTIFICATIONS_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));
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

    private void setCreatedAt(Long notificationId, LocalDateTime createdAt) {
        jdbcTemplate.update(
                "UPDATE notifications SET created_at = ? WHERE id = ?",
                createdAt, notificationId);
    }

    private void markAsRead(Long notificationId) {
        jdbcTemplate.update(
                "UPDATE notifications SET is_read = true WHERE id = ?",
                notificationId);
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    private WatchingRoom createRoom(Member host, boolean isPublic) {
        return WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030") // 비공개방은 입장 코드가 꼭 있어야 한다 (WatchingRoom 생성자 검증)
                .startAt(LocalDateTime.of(2026, 11, 20, 20, 0))
                .build();
    }
}
