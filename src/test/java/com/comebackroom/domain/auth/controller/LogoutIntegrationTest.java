package com.comebackroom.domain.auth.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.auth.dto.IssuedTokenResult;
import com.comebackroom.domain.auth.dto.request.LoginRequest;
import com.comebackroom.domain.auth.service.AuthService;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("로그아웃 API")
class LogoutIntegrationTest {

    private static final String LOGOUT_URL = "/api/v1/auth/logout";
    private static final String REFRESH_URL = "/api/v1/auth/refresh";
    private static final String LOGIN_ID = "logoutuser";
    private static final String PASSWORD = "password123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Member member;
    private IssuedTokenResult session;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(Member.createLocalMember(
                LOGIN_ID, passwordEncoder.encode(PASSWORD), "logout@example.com"
        ));
        session = authService.login(new LoginRequest(LOGIN_ID, PASSWORD));
    }

    @AfterEach
    void tearDown() {
        memberRepository.delete(member);
    }

    @Test
    @DisplayName("현재 세션의 재발급만 막고 같은 회원의 다른 세션은 유지한다")
    void revokesOnlyCurrentSession() throws Exception {
        IssuedTokenResult otherSession = authService.login(new LoginRequest(LOGIN_ID, PASSWORD));

        mockMvc.perform(post(LOGOUT_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .cookie(refreshCookie(session)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("LOGOUT_SUCCESS"))
                .andExpect(jsonPath("$.message").value("로그아웃되었습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()));

        mockMvc.perform(post(REFRESH_URL).cookie(refreshCookie(session)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        mockMvc.perform(post(REFRESH_URL).cookie(refreshCookie(otherSession)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("TOKEN_REFRESH_SUCCESS"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "Bearer invalid-token")
    @DisplayName("Access Token이 없거나 유효하지 않으면 401 INVALID_TOKEN을 반환한다")
    void rejectsInvalidAccessToken(String authorization) throws Exception {
        var request = post(LOGOUT_URL).cookie(refreshCookie(session));
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }

        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andExpect(jsonPath("$.message").value("유효하지 않은 인증 정보입니다."))
                .andExpect(jsonPath("$.path").value(LOGOUT_URL))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Refresh Token 쿠키가 없으면 401 INVALID_TOKEN을 반환한다")
    void rejectsMissingRefreshToken() throws Exception {
        mockMvc.perform(post(LOGOUT_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    @DisplayName("다른 회원의 Refresh Token을 무효화할 수 없다")
    void rejectsAnotherMembersRefreshToken() throws Exception {
        Member otherMember = memberRepository.save(Member.createLocalMember(
                "otherlogoutuser", member.getPassword(), "other-logout@example.com"
        ));

        try {
            String otherAccessToken = jwtTokenProvider.createAccessToken(otherMember.getId());

            mockMvc.perform(post(LOGOUT_URL)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherAccessToken)
                            .cookie(refreshCookie(session)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
            mockMvc.perform(post(REFRESH_URL).cookie(refreshCookie(session)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("TOKEN_REFRESH_SUCCESS"));
        } finally {
            memberRepository.delete(otherMember);
        }
    }

    private static Cookie refreshCookie(IssuedTokenResult session) {
        return new Cookie("refreshToken", session.refreshToken());
    }
}
