package com.comebackroom.domain.member.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.dto.request.UpdateNicknameRequest;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("닉네임 수정 API")
class NicknameUpdateIntegrationTest {

    private static final String NICKNAME_URL = "/api/v1/profiles/me/nickname";
    private static final String INITIAL_NICKNAME = "기존닉네임";
    private static final String OTHER_NICKNAME = "다른닉네임";
    private static final String NEW_NICKNAME = "퍼비A1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ProfileRepository profileRepository;

    private Profile profile;
    private Profile otherProfile;

    @BeforeEach
    void setUp() {
        profile = saveProfile("nicknameowner", INITIAL_NICKNAME);
        otherProfile = saveProfile("nicknameother", OTHER_NICKNAME);
    }

    @AfterEach
    void tearDown() {
        profileRepository.deleteAllById(List.of(profile.getId(), otherProfile.getId()));
        memberRepository.deleteAllById(List.of(profile.getMember().getId(), otherProfile.getMember().getId()));
    }

    @Test
    @DisplayName("인증된 회원의 닉네임을 수정하고 저장한 값을 반환한다")
    void updatesAuthenticatedMembersNickname() throws Exception {
        mockMvc.perform(authenticatedRequest(profile, NEW_NICKNAME)
                        .param("memberId", otherProfile.getMember().getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("NICKNAME_UPDATED"))
                .andExpect(jsonPath("$.message").value("닉네임이 수정되었습니다."))
                .andExpect(jsonPath("$.data.nickname").value(NEW_NICKNAME));

        assertThat(getSavedNickname(profile)).isEqualTo(NEW_NICKNAME);
        assertThat(getSavedNickname(otherProfile)).isEqualTo(OTHER_NICKNAME);
    }

    @Test
    @DisplayName("현재 닉네임을 다시 요청하면 성공한다")
    void acceptsCurrentNickname() throws Exception {
        mockMvc.perform(authenticatedRequest(profile, INITIAL_NICKNAME))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("NICKNAME_UPDATED"))
                .andExpect(jsonPath("$.data.nickname").value(INITIAL_NICKNAME));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"가", "닉 네임", "nickname!", "abcdefghijk"})
    @DisplayName("허용된 문자나 길이를 벗어난 닉네임은 400을 반환한다")
    void rejectsInvalidNickname(String nickname) throws Exception {
        mockMvc.perform(authenticatedRequest(profile, nickname))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    @DisplayName("다른 회원이 사용 중인 닉네임은 409를 반환하고 기존 값을 유지한다")
    void rejectsNicknameUsedByAnotherMember() throws Exception {
        mockMvc.perform(authenticatedRequest(profile, OTHER_NICKNAME))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_NICKNAME"))
                .andExpect(jsonPath("$.message").value("이미 사용 중인 닉네임입니다."))
                .andExpect(jsonPath("$.path").value(NICKNAME_URL))
                .andExpect(jsonPath("$.timestamp").exists());

        assertThat(getSavedNickname(profile)).isEqualTo(INITIAL_NICKNAME);
    }

    @Test
    @DisplayName("두 회원이 동시에 같은 닉네임을 요청하면 한 회원만 변경된다")
    void acceptsOnlyOneConcurrentUpdateForTheSameNickname() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = executor.submit(() -> updateTogether(start, profile));
            Future<Integer> second = executor.submit(() -> updateTogether(start, otherProfile));

            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }

        assertThat(List.of(getSavedNickname(profile), getSavedNickname(otherProfile)))
                .containsOnlyOnce(NEW_NICKNAME);
    }

    @Test
    @DisplayName("인증되지 않은 닉네임 수정은 401을 반환한다")
    void rejectsUnauthenticatedRequest() throws Exception {
        mockMvc.perform(patch(NICKNAME_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateNicknameRequest(NEW_NICKNAME))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private Profile saveProfile(String loginId, String nickname) {
        Member member = memberRepository.save(Member.createLocalMember(
                loginId, "encoded-password", loginId + "@example.com"
        ));
        return profileRepository.save(Profile.builder().member(member).nickname(nickname).build());
    }

    private String getSavedNickname(Profile savedProfile) {
        return profileRepository.findById(savedProfile.getId()).orElseThrow().getNickname();
    }

    private MockHttpServletRequestBuilder authenticatedRequest(Profile owner, String nickname) {
        String token = jwtTokenProvider.createAccessToken(owner.getMember().getId());
        return patch(NICKNAME_URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateNicknameRequest(nickname)));
    }

    private int updateTogether(CyclicBarrier start, Profile owner) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return mockMvc.perform(authenticatedRequest(owner, NEW_NICKNAME))
                .andReturn().getResponse().getStatus();
    }
}
