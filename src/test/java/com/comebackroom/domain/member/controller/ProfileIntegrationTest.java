package com.comebackroom.domain.member.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("내 프로필 조회 API")
class ProfileIntegrationTest {

    private static final String PROFILE_URL = "/api/v1/profiles/me";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ProfileRepository profileRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private Member member;

    @BeforeEach
    void setUp() {
        member = saveMember("profileuser");
    }

    @Test
    @DisplayName("요청에 다른 회원 ID가 있어도 인증된 회원의 닉네임과 이미지 URL을 반환한다")
    void returnsAuthenticatedMembersProfile() throws Exception {
        String imageUrl = "https://example.com/profile/image.jpg";
        saveProfile(member, "내프로필", imageUrl);
        Member otherMember = saveMember("otherprofile");
        saveProfile(otherMember, "다른프로필", "https://example.com/profile/other.jpg");

        mockMvc.perform(authenticatedRequest().param("memberId", otherMember.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("PROFILE_FOUND"))
                .andExpect(jsonPath("$.message").value("프로필 조회에 성공했습니다."))
                .andExpect(jsonPath("$.data.nickname").value("내프로필"))
                .andExpect(jsonPath("$.data.profileImageUrl").value(imageUrl));
    }

    @Test
    @DisplayName("등록한 프로필 사진이 없으면 profileImageUrl에 null을 반환한다")
    void returnsNullImageUrlWhenNoPhotoIsRegistered() throws Exception {
        saveProfile(member, "기본프로필", null);

        mockMvc.perform(authenticatedRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PROFILE_FOUND"))
                .andExpect(jsonPath("$.data.nickname").value("기본프로필"))
                .andExpect(jsonPath("$.data.profileImageUrl").value(nullValue()));
    }

    @Test
    @DisplayName("인증된 회원의 프로필이 없으면 404 PROFILE_NOT_FOUND를 반환한다")
    void returnsNotFoundWhenProfileIsMissing() throws Exception {
        mockMvc.perform(authenticatedRequest())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("프로필을 찾을 수 없습니다."))
                .andExpect(jsonPath("$.path").value(PROFILE_URL))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("인증 정보가 없으면 공통 401 UNAUTHORIZED를 반환한다")
    void rejectsUnauthenticatedRequest() throws Exception {
        mockMvc.perform(get(PROFILE_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private Member saveMember(String loginId) {
        return memberRepository.save(Member.createLocalMember(
                loginId, "encoded-password", loginId + "@example.com"
        ));
    }

    private void saveProfile(Member owner, String nickname, String imageUrl) {
        profileRepository.save(Profile.builder()
                .member(owner)
                .nickname(nickname)
                .profileImageUrl(imageUrl)
                .build());
    }

    private MockHttpServletRequestBuilder authenticatedRequest() {
        String accessToken = jwtTokenProvider.createAccessToken(member.getId());
        return get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
}
