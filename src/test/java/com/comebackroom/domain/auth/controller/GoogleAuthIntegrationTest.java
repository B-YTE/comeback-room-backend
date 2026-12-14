package com.comebackroom.domain.auth.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.auth.dto.request.GoogleSignUpRequest;
import com.comebackroom.domain.auth.entity.GoogleSignupToken;
import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.auth.repository.GoogleSignupTokenRepository;
import com.comebackroom.domain.auth.service.GoogleAuthService;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.enums.Provider;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.security.refresh.RefreshTokenGenerator;
import com.comebackroom.global.security.refresh.RefreshTokenHasher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.google-oauth.enabled=true",
        "app.google-oauth.client-id=test-google-client",
        "app.google-oauth.client-secret=test-google-secret",
        "app.google-oauth.callback-url=https://api.example.com/api/v1/oauth2/callback/google",
        "app.google-oauth.frontend-url=https://frontend.example.com"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GoogleAuthIntegrationTest {

    private static final String EMAIL = "oidc-member@example.com";
    private static final String SUBJECT = "test-google-subject";
    private static final String NICKNAME = "구글회원";
    private static final String CALLBACK = "/api/v1/oauth2/callback/google";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private GoogleAuthService googleAuthService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private GoogleSignupTokenRepository tokenRepository;
    @Autowired private RefreshTokenGenerator tokenGenerator;
    @Autowired private RefreshTokenHasher tokenHasher;

    @AfterEach
    void cleanUp() {
        tokenRepository.deleteAll();
        for (Provider provider : Provider.values()) {
            memberRepository.findByEmailIgnoreCaseAndProvider(EMAIL, provider).ifPresent(member -> {
                profileRepository.findByMemberId(member.getId()).ifPresent(profileRepository::delete);
                memberRepository.delete(member);
            });
        }
    }

    @Test
    void redirectsToGoogleAndReturnsRejectedConsentToLogin() throws Exception {
        var start = mvc.perform(get("/api/v1/oauth2/authorization/google"))
                .andExpect(status().isFound())
                .andReturn();

        String location = start.getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).startsWith("https://accounts.google.com/");
        var params = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
        String state = params.getFirst("state");
        assertThat(state).isNotBlank();
        assertThat(params.getFirst("redirect_uri"))
                .isIn("https://api.example.com" + CALLBACK, "https%3A%2F%2Fapi.example.com%2Fapi%2Fv1%2Foauth2%2Fcallback%2Fgoogle");

        mvc.perform(get(CALLBACK).param("error", "access_denied").param("state", state)
                        .session((MockHttpSession) start.getRequest().getSession(false)))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "https://frontend.example.com/login?error=google_login_failed"));
    }

    @Test
    void registersAndIssuesTokensOnceAndFindsReturningMemberBySubject() throws Exception {
        String signupToken = googleAuthService.login(SUBJECT, "OIDC-MEMBER@example.com", true).signupToken();
        assertThat(memberRepository.existsByEmailIgnoreCase(EMAIL)).isFalse();
        var request = new GoogleSignUpRequest(signupToken, NICKNAME, true, true);

        register(request).andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("MEMBER_CREATED"))
                .andExpect(jsonPath("$.data.accessToken").isString())
                .andExpect(cookie().httpOnly("refreshToken", true));
        Member member = memberRepository.findByProviderAndProviderId(Provider.GOOGLE, SUBJECT).orElseThrow();
        assertThat(member.getEmail()).isEqualTo(EMAIL);
        assertThat(profileRepository.findByMemberId(member.getId()).orElseThrow().getNickname()).isEqualTo(NICKNAME);

        register(request).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GOOGLE_LOGIN_FAILED"));
        var returning = googleAuthService.login(SUBJECT, "changed@example.com", true);
        assertThat(returning.session().accessToken()).isNotBlank();
        assertThat(returning.signupToken()).isNull();
    }

    @Test
    void rejectsUnverifiedEmailAndAnExistingLocalAccount() {
        assertThatThrownBy(() -> googleAuthService.login(SUBJECT, EMAIL, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.GOOGLE_LOGIN_FAILED));
        memberRepository.save(Member.createLocalMember("localoidc", "stored-password", EMAIL));
        assertThatThrownBy(() -> googleAuthService.login(SUBJECT, EMAIL, true))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.DUPLICATE_MEMBER));
        assertThat(tokenRepository.count()).isZero();
    }

    @Test
    void rejectsExpiredSignupToken() throws Exception {
        String token = tokenGenerator.generateToken();
        tokenRepository.save(new GoogleSignupToken(tokenHasher.hashToken(token), SUBJECT, EMAIL,
                Instant.now().minusSeconds(1)));
        register(new GoogleSignUpRequest(token, NICKNAME, true, true))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GOOGLE_LOGIN_FAILED"));
        assertThat(memberRepository.existsByEmailIgnoreCase(EMAIL)).isFalse();
    }

    @Test
    void allowsRetryAfterMissingConsentAndDuplicateNickname() throws Exception {
        String token = googleAuthService.login(SUBJECT, EMAIL, true).signupToken();
        register(new GoogleSignUpRequest(token, NICKNAME, false, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));

        Member other = memberRepository.save(Member.createLocalMember(
                "otheroidc", "stored-password", "otheroidc@example.com"));
        Profile otherProfile = profileRepository.save(Profile.builder().member(other).nickname(NICKNAME).build());
        try {
            register(new GoogleSignUpRequest(token, NICKNAME, true, true))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("DUPLICATE_NICKNAME"));
            register(new GoogleSignUpRequest(token, "다른이름", true, true))
                    .andExpect(status().isCreated());
        } finally {
            profileRepository.delete(otherProfile);
            memberRepository.delete(other);
        }
    }

    private ResultActions register(GoogleSignUpRequest request) throws Exception {
        return mvc.perform(post("/api/v1/auth/google/sign-up")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request)));
    }
}
