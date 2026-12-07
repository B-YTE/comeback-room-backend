package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.dto.response.NotificationResponse;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.notification.sse.NotificationSseService;
import com.comebackroom.domain.notification.sse.SseEmitterStore;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static com.comebackroom.domain.notification.enums.NotificationType.WAITING_ROOM_OPENED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("알림 SSE 연결 통합 테스트")
public class NotificationStreamIntegrationTest {

    private static final String STREAM_URL = "/api/v1/notifications/stream";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;
    @Autowired private SseEmitterStore emitterStore;
    @Autowired private NotificationSseService notificationSseService;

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
        emitterStore.findByMemberId(member.getId()).forEach(emitter -> {
            emitter.complete();
            emitterStore.remove(member.getId(), emitter);
        });
        notificationRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("연결하면 200, text/event-stream으로 connect 이벤트를 받고 저장소에 보관된다")
    void connect() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(STREAM_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted()) // 응답이 끝나지 않고 열려 있다
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        // then
        assertThat(body(result))
                .contains("event:connect")
                .contains("connected")
                .doesNotContain("id:");
        assertThat(emitterStore.findByMemberId(member.getId())).hasSize(1);
    }

    @Test
    @DisplayName("연결이 끝나면 저장소에서 연결을 지운다")
    void removeEmitterWhenCompleted() throws Exception {
        // given
        MvcResult result = openStream(member);
        assertThat(emitterStore.findByMemberId(member.getId())).hasSize(1);

        // when: 서버 쪽에서 연결 종료 -> 비동기 요청 마무리
        emitterStore.findByMemberId(member.getId()).forEach(SseEmitter::complete);
        mockMvc.perform(asyncDispatch(result));

        // then
        assertThat(emitterStore.findByMemberId(member.getId())).isEmpty();
    }

    @Test
    @DisplayName("토큰 없이 연결하면 401 UNAUTHORIZED를 반환한다")
    void failToConnectWithoutToken() throws Exception {
        mockMvc.perform(get(STREAM_URL).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Last-Event-ID 헤더를 보내면 그 id 이후의 내 알림만 오래된 순서로 보낸다")
    void resendAfterLastEventIdHeader() throws Exception {
        // given
        Notification received = saveNotification(member, "이미 받은 알림");
        Notification missed1 = saveNotification(member, "놓친 알림1");
        Notification missed2 = saveNotification(member, "놓친 알림2");
        Notification othersNotification = saveNotification(otherMember, "다른 회원 알림");

        // when
        MvcResult result = openStream(get(STREAM_URL)
                .header(HttpHeaders.AUTHORIZATION, bearerToken(member))
                .header("Last-Event-ID", received.getId()));

        // then
        String body = body(result);
        assertThat(body)
                .contains(idLine(missed1), idLine(missed2))
                .doesNotContain(idLine(received))
                .doesNotContain(idLine(othersNotification));
        assertThat(body.indexOf(idLine(missed1))).isLessThan(body.indexOf(idLine(missed2)));
    }

    @Test
    @DisplayName("lastEventId 쿼리로 보내도 그 id 이후 알림만 보낸다")
    void resendAfterLastEventIdParam() throws Exception {
        // given
        Notification received = saveNotification(member, "이미 받은 알림");
        Notification missed = saveNotification(member, "놓친 알림");

        // when
        MvcResult result = openStream(get(STREAM_URL)
                .header(HttpHeaders.AUTHORIZATION, bearerToken(member))
                .param("lastEventId", String.valueOf(received.getId())));

        // then
        assertThat(body(result))
                .contains(idLine(missed))
                .doesNotContain(idLine(received));
    }

    @Test
    @DisplayName("생성 후 30일이 지난 알림은 다시 보내지 않는다")
    void excludeExpiredOnResend() throws Exception {
        // given
        Notification received = saveNotification(member, "이미 받은 알림");
        Notification expired = saveNotification(member, "31일 지난 알림");
        Notification recent = saveNotification(member, "최근 알림");
        setCreatedAt(expired.getId(), now.minusDays(31));

        // when
        MvcResult result = openStream(get(STREAM_URL)
                .header(HttpHeaders.AUTHORIZATION, bearerToken(member))
                .header("Last-Event-ID", received.getId()));

        // then
        assertThat(body(result))
                .contains(idLine(recent))
                .doesNotContain(idLine(expired));
    }

    @Test
    @DisplayName("탭 2개로 연결한 회원은 두 탭 모두 notification 이벤트를 받는다")
    void sendNotificationToAllTabs() throws Exception {
        // given
        MvcResult firstTab = openStream(member);
        MvcResult secondTab = openStream(member);
        Notification notification = saveNotification(member, "대기방이 열렸습니다.");

        // when
        notificationSseService.sendNotification(member.getId(), NotificationResponse.from(notification));

        // then
        for (MvcResult tab : List.of(firstTab, secondTab)) {
            assertThat(body(tab))
                    .contains(idLine(notification))
                    .contains("event:notification")
                    .contains("\"notificationId\":" + notification.getId() + ",")
                    .contains("대기방이 열렸습니다.");
        }
    }

    @Test
    @DisplayName("heartbeat 전송에 실패한 연결만 지우고 나머지는 heartbeat를 받는다")
    void removeOnlyFailedEmitterOnHeartbeat() throws Exception {
        // given
        MvcResult healthTab = openStream(member);
        SseEmitter brokenTab = new SseEmitter() {
            @Override
            public void send(SseEventBuilder builder) throws IOException {
                throw new IOException("연결 끊김");
            }
        };
        emitterStore.save(member.getId(), brokenTab);

        // when
        notificationSseService.sendHeartbeat();

        // then
        assertThat(emitterStore.findByMemberId(member.getId()))
                .hasSize(1)
                .doesNotContain(brokenTab);
        assertThat(body(healthTab))
                .contains("event:heartbeat")
                .contains("ping");

    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    private MvcResult openStream(Member member) throws Exception {
        return openStream(get(STREAM_URL).header(HttpHeaders.AUTHORIZATION, bearerToken(member)));
    }

    private MvcResult openStream(MockHttpServletRequestBuilder requestBuilder) throws Exception {
        return mockMvc.perform(requestBuilder.accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
    }

    // 지금까지 응답에 쓰인 SSE 텍스트
    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // 줄바꿈까지 포함
    private String idLine(Notification notification) {
        return "id:" + notification.getId() + "\n";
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
