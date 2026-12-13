package com.comebackroom.domain.auth.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.auth.dto.IssuedTokenResult;
import com.comebackroom.domain.auth.dto.request.LoginRequest;
import com.comebackroom.domain.auth.dto.request.PasswordResetCodeRequest;
import com.comebackroom.domain.auth.dto.request.ResetPasswordRequest;
import com.comebackroom.domain.auth.dto.request.SendEmailVerificationCodeRequest;
import com.comebackroom.domain.auth.dto.request.VerifyEmailVerificationCodeRequest;
import com.comebackroom.domain.auth.entity.EmailVerification;
import com.comebackroom.domain.auth.enums.EmailVerificationPurpose;
import com.comebackroom.domain.auth.repository.EmailVerificationRepository;
import com.comebackroom.domain.auth.service.AuthService;
import com.comebackroom.domain.auth.service.EmailVerificationCodeGenerator;
import com.comebackroom.domain.auth.service.EmailVerificationHasher;
import com.comebackroom.domain.auth.service.PasswordResetService;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.global.email.EmailMessage;
import com.comebackroom.global.email.EmailSender;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.comebackroom.domain.auth.enums.EmailVerificationPurpose.FIND_ID;
import static com.comebackroom.domain.auth.enums.EmailVerificationPurpose.PASSWORD_RESET;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("비밀번호 재설정 API")
class PasswordResetIntegrationTest {

    private static final String RESET_REQUEST_URL = "/api/v1/auth/password/reset-request";
    private static final String RESET_URL = "/api/v1/auth/password/reset";
    private static final String SEND_URL = "/api/v1/auth/email/send";
    private static final String VERIFY_URL = "/api/v1/auth/email/verify";
    private static final String LOGIN_URL = "/api/v1/auth/login";
    private static final String REFRESH_URL = "/api/v1/auth/refresh";
    private static final String LOGIN_ID = "resetuser";
    private static final String EMAIL = "reset@example.com";
    private static final String CODE = "123456";
    private static final String OLD_PASSWORD = "password123!";
    private static final String NEW_PASSWORD = "newPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private EmailVerificationRepository verificationRepository;

    @Autowired
    private EmailVerificationHasher hasher;

    @Autowired
    private PasswordResetService passwordResetService;

    @Autowired
    private AuthService authService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private EmailSender emailSender;

    @MockitoBean
    private EmailVerificationCodeGenerator codeGenerator;

    @MockitoBean
    private Clock clock;

    private Member member;
    private Instant now;

    @BeforeEach
    void setUp() {
        // 만료 경계에서 PostgreSQL의 TIMESTAMP 정밀도에 맞춰 비교한다.
        now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        given(clock.instant()).willReturn(now);
        given(codeGenerator.generateCode()).willReturn(CODE);
        member = memberRepository.save(Member.createLocalMember(LOGIN_ID, passwordEncoder.encode(OLD_PASSWORD), EMAIL));
    }

    @AfterEach
    void tearDown() {
        verificationRepository.findByEmailAndPurpose(EMAIL, FIND_ID).ifPresent(verificationRepository::delete);
        verificationRepository.findByEmailAndPurpose(EMAIL, PASSWORD_RESET).ifPresent(verificationRepository::delete);
        memberRepository.delete(member);
    }

    @Test
    @DisplayName("비밀번호를 변경하고 해당 회원의 모든 Refresh Token을 폐기한다")
    void changesPasswordAndRevokesAllMemberSessions() throws Exception {
        IssuedTokenResult firstSession = authService.login(new LoginRequest(LOGIN_ID, OLD_PASSWORD));
        IssuedTokenResult secondSession = authService.login(new LoginRequest(LOGIN_ID, OLD_PASSWORD));
        Member otherMember = memberRepository.save(Member.createLocalMember(
                "otherresetuser", member.getPassword(), "other-reset@example.com"
        ));

        try {
            IssuedTokenResult otherSession = authService.login(new LoginRequest(otherMember.getLoginId(), OLD_PASSWORD));
            String token = issueResetToken();
            ArgumentCaptor<EmailMessage> message = ArgumentCaptor.forClass(EmailMessage.class);
            verify(emailSender).send(message.capture());
            assertThat(message.getValue().recipient()).isEqualTo(EMAIL);
            assertThat(message.getValue().text()).contains("비밀번호 재설정", CODE);

            reset(token, NEW_PASSWORD, NEW_PASSWORD)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(200))
                    .andExpect(jsonPath("$.code").value("PASSWORD_RESET_SUCCESS"))
                    .andExpect(jsonPath("$.message").value("비밀번호가 재설정되었습니다."))
                    .andExpect(jsonPath("$.data").value(nullValue()))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

            assertRefreshRejected(firstSession);
            assertRefreshRejected(secondSession);
            refresh(otherSession).andExpect(status().isOk());
            assertThat(jwtDecoder.decode(firstSession.accessToken()).getSubject()).isEqualTo(member.getId().toString());

            assertResetRejected(token, OLD_PASSWORD, OLD_PASSWORD);
            postJson(LOGIN_URL, new LoginRequest(LOGIN_ID, OLD_PASSWORD)).andExpect(status().isUnauthorized());
            postJson(LOGIN_URL, new LoginRequest(LOGIN_ID, NEW_PASSWORD)).andExpect(status().isOk());
        } finally {
            memberRepository.delete(otherMember);
        }
    }

    @Test
    @DisplayName("아이디와 이메일이 일치하지 않으면 인증코드를 발송하지 않는다")
    void rejectsMismatchedAccountInformation() throws Exception {
        postJson(RESET_REQUEST_URL, new PasswordResetCodeRequest(LOGIN_ID, "wrong@example.com"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACCOUNT_INFORMATION"))
                .andExpect(jsonPath("$.message").value("입력한 계정 정보를 확인해주세요."))
                .andExpect(jsonPath("$.path").value(RESET_REQUEST_URL));
        postJson(RESET_REQUEST_URL, new PasswordResetCodeRequest(null, EMAIL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACCOUNT_INFORMATION"));
        verifyNoInteractions(emailSender);
    }

    @Test
    @DisplayName("비밀번호 재설정 전용 요청에서 발급한 코드만 재설정에 사용할 수 있다")
    void requiresAccountBoundResetCode() throws Exception {
        postJson(SEND_URL, new SendEmailVerificationCodeRequest(EMAIL, PASSWORD_RESET))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
        verifyNoInteractions(emailSender);

        LocalDateTime issuedAt = LocalDateTime.ofInstant(now, ZoneId.of("Asia/Seoul"));
        verificationRepository.save(EmailVerification.issue(EMAIL, PASSWORD_RESET,
                hasher.hashVerificationCode(EMAIL, PASSWORD_RESET, CODE), issuedAt.plusMinutes(5), issuedAt));
        verifyCode(PASSWORD_RESET)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));
    }

    @Test
    @DisplayName("비밀번호 형식 또는 확인 값이 잘못되면 같은 토큰으로 다시 요청할 수 있다")
    void preservesTokenWhenPasswordIsInvalid() throws Exception {
        String token = issueResetToken();
        assertResetRejected(token, "short1", "short1");
        assertResetRejected(token, "12345678", "12345678");
        assertResetRejected(token, "lettersOnly", "lettersOnly");
        assertResetRejected(token, NEW_PASSWORD, OLD_PASSWORD);
        assertResetRejected(token, "가".repeat(24) + "a1", "가".repeat(24) + "a1");
        postJson(LOGIN_URL, new LoginRequest(LOGIN_ID, OLD_PASSWORD)).andExpect(status().isOk());
        reset(token, NEW_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("만료된 재설정 토큰과 아이디 찾기 토큰을 거절한다")
    void rejectsExpiredAndWrongPurposeTokens() throws Exception {
        postJson(SEND_URL, new SendEmailVerificationCodeRequest(EMAIL, FIND_ID)).andExpect(status().isOk());
        String findIdToken = readVerificationToken(FIND_ID);
        assertResetRejected(findIdToken, NEW_PASSWORD, NEW_PASSWORD);

        String resetToken = issueResetToken();
        given(clock.instant()).willReturn(now.plus(Duration.ofMinutes(30)));
        assertResetRejected(resetToken, NEW_PASSWORD, NEW_PASSWORD);
        postJson(LOGIN_URL, new LoginRequest(LOGIN_ID, OLD_PASSWORD)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("재설정 트랜잭션이 롤백되면 비밀번호와 두 종류의 토큰을 유지한다")
    void rollsBackPasswordChangeAndTokenUpdatesTogether() throws Exception {
        IssuedTokenResult session = authService.login(new LoginRequest(LOGIN_ID, OLD_PASSWORD));
        String token = issueResetToken();

        transactionTemplate.executeWithoutResult(status -> {
            passwordResetService.resetPassword(new ResetPasswordRequest(token, NEW_PASSWORD, NEW_PASSWORD));
            status.setRollbackOnly();
        });

        postJson(LOGIN_URL, new LoginRequest(LOGIN_ID, OLD_PASSWORD)).andExpect(status().isOk());
        refresh(session).andExpect(status().isOk());
        reset(token, NEW_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("하나의 재설정 토큰으로 동시에 요청해도 한 건만 성공한다")
    void allowsOnlyOneConcurrentResetForAToken() throws Exception {
        String token = issueResetToken();
        var requestsReady = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                requestsReady.await(5, TimeUnit.SECONDS);
                return reset(token, NEW_PASSWORD, NEW_PASSWORD).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                requestsReady.await(5, TimeUnit.SECONDS);
                return reset(token, NEW_PASSWORD, NEW_PASSWORD).andReturn().getResponse().getStatus();
            });
            assertThat(new int[] {first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(200, 400);
        }
    }

    private String issueResetToken() throws Exception {
        postJson(RESET_REQUEST_URL, new PasswordResetCodeRequest(LOGIN_ID, "RESET@EXAMPLE.COM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PASSWORD_RESET_REQUESTED"))
                .andExpect(jsonPath("$.message").value("비밀번호 재설정을 위한 인증코드가 발송되었습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()));
        return readVerificationToken(PASSWORD_RESET);
    }

    private String readVerificationToken(EmailVerificationPurpose purpose) throws Exception {
        String response = verifyCode(purpose)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFIED"))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("verificationToken").stringValue();
    }

    private ResultActions verifyCode(EmailVerificationPurpose purpose) throws Exception {
        return postJson(VERIFY_URL, new VerifyEmailVerificationCodeRequest(EMAIL, CODE, purpose));
    }

    private ResultActions reset(String token, String password, String confirmation) throws Exception {
        return postJson(RESET_URL, new ResetPasswordRequest(token, password, confirmation));
    }

    private void assertResetRejected(String token, String password, String confirmation) throws Exception {
        reset(token, password, confirmation)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD_RESET_REQUEST"))
                .andExpect(jsonPath("$.path").value(RESET_URL));
    }

    private ResultActions refresh(IssuedTokenResult session) throws Exception {
        return mockMvc.perform(post(REFRESH_URL).cookie(new Cookie("refreshToken", session.refreshToken())));
    }

    private void assertRefreshRejected(IssuedTokenResult session) throws Exception {
        refresh(session).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    private ResultActions postJson(String url, Object body) throws Exception {
        return mockMvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }
}
