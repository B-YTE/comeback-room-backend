package com.comebackroom.domain.member.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.auth.dto.request.GoogleSignUpRequest;
import com.comebackroom.domain.auth.dto.request.LoginRequest;
import com.comebackroom.domain.auth.dto.request.SignUpRequest;
import com.comebackroom.domain.auth.entity.EmailVerification;
import com.comebackroom.domain.auth.enums.EmailVerificationPurpose;
import com.comebackroom.domain.auth.repository.EmailVerificationRepository;
import com.comebackroom.domain.auth.service.AuthService;
import com.comebackroom.domain.auth.service.EmailVerificationHasher;
import com.comebackroom.domain.auth.service.GoogleAuthService;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.enums.Provider;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.member.service.ProfileImageService;
import com.comebackroom.domain.member.storage.ProfileImageStorage;
import com.comebackroom.domain.notification.sse.SseEmitterStore;
import com.comebackroom.domain.poll.entity.Poll;
import com.comebackroom.domain.poll.entity.PollVote;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import com.comebackroom.global.websocket.session.RoomSessionRegistry;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.comebackroom.global.websocket.interceptor.StompAuthChannelInterceptor.MEMBER_ID_ATTRIBUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.profile-image.base-url=https://cdn.example.com/")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class MemberWithdrawalIntegrationTest {

    private static final String WITHDRAW_URL = "/api/v1/members/me";
    private static final String PASSWORD = "password123";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private EmailVerificationRepository emailVerificationRepository;
    @Autowired private ChatRepository chatRepository;
    @Autowired private AuthService authService;
    @Autowired private EmailVerificationHasher emailVerificationHasher;
    @Autowired private GoogleAuthService googleAuthService;
    @Autowired private ProfileImageService profileImageService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private EntityManager entityManager;
    @Autowired private Clock clock;
    @Autowired private RoomSessionRegistry roomSessionRegistry;
    @Autowired private SseEmitterStore sseEmitterStore;

    @MockitoBean private ProfileImageStorage storage;

    @Test
    void rejectsUnauthenticatedWithdrawalWithTheDocumentedResponse() throws Exception {
        mvc.perform(delete(WITHDRAW_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("로그인이 필요한 요청입니다."))
                .andExpect(jsonPath("$.path").value(WITHDRAW_URL));
    }

    @Test
    void anonymizesTheCurrentMemberAndKeepsActivityWhileRevokingBothSessions() throws Exception {
        Member member = saveLocalMember("leaveuser", "시청자");
        Member other = saveLocalMember("otheruser", "다른회원");
        Long memberId = member.getId();
        var login = new LoginRequest(member.getLoginId(), PASSWORD);
        var firstSession = authService.login(login);
        var secondSession = authService.login(login);
        LocalDateTime now = LocalDateTime.now(clock);
        var verification = EmailVerification.issue(member.getEmail(), EmailVerificationPurpose.PASSWORD_RESET,
                "a".repeat(64), now.plusMinutes(5), now);
        verification.bindPasswordResetMember(memberId);
        emailVerificationRepository.save(verification);

        WatchingRoom room = saveRoom(member, now);
        entityManager.persist(RoomParticipant.builder().room(room).member(other).build());
        entityManager.persist(Chat.builder().messageId(UUID.randomUUID().toString()).room(room).member(member)
                .videoPositionSeconds(10).content("시청방 채팅").build());
        Poll poll = Poll.create(room, "다음 영상", List.of("첫 번째", "두 번째"), now, 5);
        entityManager.persist(poll);
        PollVote vote = PollVote.builder().poll(poll).member(member).pollOption(poll.getPollOptionList().getFirst()).build();
        entityManager.persist(vote);

        mvc.perform(delete(WITHDRAW_URL).param("memberId", other.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + firstSession.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("MEMBER_DELETED"))
                .andExpect(jsonPath("$.message").value("회원 탈퇴가 완료되었습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(cookie().maxAge("refreshToken", 0));

        entityManager.flush();
        entityManager.clear();
        Member withdrawn = memberRepository.findById(memberId).orElseThrow();
        assertThat(withdrawn.getWithdrawnAt()).isNotNull();
        assertThat(withdrawn.getLoginId()).isNull();
        assertThat(withdrawn.getEmail()).isNull();
        assertThat(withdrawn.getPassword()).isNull();
        assertThat(emailVerificationRepository.findById(verification.getId())).isEmpty();
        assertThat(memberRepository.findById(other.getId()).orElseThrow().getWithdrawnAt()).isNull();
        assertThat(entityManager.find(WatchingRoom.class, room.getId()).isHost(memberId)).isTrue();
        assertThat(entityManager.find(PollVote.class, vote.getId()).getMember().getId()).isEqualTo(memberId);
        assertThat(chatRepository.findPageAfter(room.getId(), 0L, PageRequest.of(0, 10)))
                .singleElement().satisfies(chat -> {
                    assertThat(chat.senderNickname()).isEqualTo("탈퇴한 회원");
                    assertThat(chat.senderProfileImageUrl()).isNull();
                    assertThat(chat.content()).isEqualTo("시청방 채팅");
                });

        mvc.perform(get("/api/v1/profiles/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + secondSession.accessToken()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(delete(WITHDRAW_URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + firstSession.accessToken()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        for (var session : List.of(firstSession, secondSession)) {
            mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refreshToken", session.refreshToken())))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        }
        postJson("/api/v1/auth/login", login).andExpect(status().isUnauthorized());
    }

    @Test
    void releasesLocalIdentifiersAndGoogleIdentityForNewAccounts() throws Exception {
        String localNickname = "로컬회원";
        String googleNickname = "구글회원";
        String localEmail = "reuseuser@example.com";
        String googleEmail = "leavegoogle@example.com";
        String subject = "withdrawal-google-subject";
        Member local = saveLocalMember("reuseuser", localNickname);
        Member google = memberRepository.save(Member.createGoogleMember(googleEmail, subject));
        saveProfile(google, googleNickname, null);

        withdraw(local.getId()).andExpect(status().isOk());
        withdraw(google.getId()).andExpect(status().isOk());
        assertThat(google.getProviderId()).isNull();
        assertThat(profileRepository.findByMemberId(local.getId()).orElseThrow().getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(profileRepository.findByMemberId(google.getId()).orElseThrow().getNickname()).isEqualTo("탈퇴한 회원");

        postJson("/api/v1/auth/sign-up", verifiedLocalSignup(localEmail, localNickname))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("MEMBER_CREATED"));
        assertThat(memberRepository.findByLoginId("reuseuser").orElseThrow().getId()).isNotEqualTo(local.getId());

        String token = googleAuthService.login(subject, googleEmail, true).signupToken();
        postJson("/api/v1/auth/google/sign-up", new GoogleSignUpRequest(token, googleNickname, true, true))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("MEMBER_CREATED"));
        assertThat(memberRepository.findByProviderAndProviderId(Provider.GOOGLE, subject).orElseThrow().getId())
                .isNotEqualTo(google.getId());
    }

    @Test
    void removesThePublicImageAndRetriesItsStorageDeletion() throws Exception {
        Member member = memberRepository.save(Member.createGoogleMember("photo@example.com", "leave-photo"));
        String key = "profiles/" + member.getId() + "/" + UUID.randomUUID() + ".png";
        Profile profile = saveProfile(member, "사진회원", "https://cdn.example.com/" + key);
        willThrow(new IllegalStateException("temporary storage failure")).willDoNothing().given(storage).delete(key);

        withdraw(member.getId()).andExpect(status().isOk());
        assertThat(profile.getProfileImageUrl()).isNull();
        assertThat(profile.getPendingImageDeletionKey()).isEqualTo(key);

        profileImageService.deleteWithdrawnProfileImages();
        assertThat(profile.getPendingImageDeletionKey()).isEqualTo(key);
        profileImageService.deleteWithdrawnProfileImages();
        entityManager.clear();
        assertThat(profileRepository.findById(profile.getId()).orElseThrow().getPendingImageDeletionKey()).isNull();
        verify(storage, times(2)).delete(key);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void handlesConcurrentWithdrawalAndClosesConnectionsOnceOnCommit() throws Exception {
        Member member = saveLocalMember("connuser", "연결회원");
        WebSocketSession socket = mock(WebSocketSession.class);
        given(socket.getId()).willReturn("member-withdrawal-session");
        given(socket.getAttributes()).willReturn(Map.of(MEMBER_ID_ATTRIBUTE, member.getId()));
        given(socket.isOpen()).willReturn(true);
        SseEmitter emitter = mock(SseEmitter.class);
        roomSessionRegistry.register(socket);
        sseEmitterStore.save(member.getId(), emitter);
        try (var executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> request = () -> {
                start.await();
                return withdraw(member.getId()).andReturn().getResponse().getStatus();
            };
            var first = executor.submit(request);
            var second = executor.submit(request);
            start.countDown();

            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 401);

            verify(socket).close(CloseStatus.POLICY_VIOLATION);
            verify(emitter).complete();
            assertThat(sseEmitterStore.findByMemberId(member.getId())).isEmpty();
        } finally {
            roomSessionRegistry.unregister(socket);
            sseEmitterStore.remove(member.getId(), emitter);
            profileRepository.findByMemberId(member.getId()).ifPresent(profileRepository::delete);
            memberRepository.deleteById(member.getId());
        }
    }

    private Member saveLocalMember(String loginId, String nickname) {
        Member member = memberRepository.save(Member.createLocalMember(
                loginId, passwordEncoder.encode(PASSWORD), loginId + "@example.com"));
        saveProfile(member, nickname, null);
        return member;
    }

    private Profile saveProfile(Member member, String nickname, String imageUrl) {
        return profileRepository.save(Profile.builder().member(member).nickname(nickname).profileImageUrl(imageUrl).build());
    }

    private WatchingRoom saveRoom(Member host, LocalDateTime now) {
        var room = WatchingRoom.builder().host(host).title("시청방").videoUrl("https://example.com/video")
                .videoTitle("영상").videoThumbnailUrl("https://example.com/thumbnail.png").videoDurationSeconds(3600)
                .maxParticipants(10).isPublic(true).startAt(now).build();
        entityManager.persist(room);
        return room;
    }

    private SignUpRequest verifiedLocalSignup(String email, String nickname) {
        String token = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now(clock);
        EmailVerificationPurpose purpose = EmailVerificationPurpose.SIGN_UP;
        EmailVerification verification = EmailVerification.issue(email, purpose, "b".repeat(64), now.plusMinutes(5), now);
        verification.completeVerification(emailVerificationHasher.hashToken(email, purpose, token), now.plusMinutes(5), now);
        emailVerificationRepository.save(verification);
        return new SignUpRequest("reuseuser", email, token, nickname, PASSWORD, PASSWORD, true, true);
    }

    private ResultActions withdraw(Long memberId) throws Exception {
        return mvc.perform(delete(WITHDRAW_URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenProvider.createAccessToken(memberId)));
    }

    private ResultActions postJson(String path, Object body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)));
    }
}
