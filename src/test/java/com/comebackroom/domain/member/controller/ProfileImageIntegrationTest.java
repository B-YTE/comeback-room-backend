package com.comebackroom.domain.member.controller;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.dto.request.CreateProfileImageUploadRequest;
import com.comebackroom.domain.member.dto.request.UpdateProfileImageRequest;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.member.service.ProfileImageService;
import com.comebackroom.domain.member.storage.ProfileImageStorage;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.profile-image.base-url=https://images.example.com/")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProfileImageIntegrationTest {

    private static final String PROFILE_URL = "/api/v1/profiles/me";
    private static final String IMAGE_URL = PROFILE_URL + "/profile-image";
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final String FILE_ID = "c89cd00b-f8cc-47b7-9982-f9c5ea9211bd";
    private static final String BASE_URL = "https://images.example.com/";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ProfileRepository profileRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private ProfileImageService profileImageService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private ProfileImageStorage storage;

    private Member member;
    private Profile profile;
    private String authorization;
    private String priorKey;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(Member.createLocalMember(
                "profilephoto", "stored-password", "profilephoto@example.com"));
        priorKey = "profiles/" + member.getId() + "/" + FILE_ID + ".png";
        profile = profileRepository.save(Profile.builder()
                .member(member).nickname("프로필사진").profileImageUrl(BASE_URL + priorKey).build());
        authorization = "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    @AfterEach
    void tearDown() {
        profileRepository.deleteById(profile.getId());
        memberRepository.deleteById(member.getId());
    }

    @Test
    void createsFiveMinuteUrlForAnAccountScopedUpload() throws Exception {
        given(storage.presignUpload(anyString(), eq("image/png"), eq(Duration.ofMinutes(5))))
                .willReturn("https://uploads.example.com/signed");

        String response = requestUpload(new CreateProfileImageUploadRequest("portrait.png", "image/png"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PRESIGNED_URL_CREATED"))
                .andExpect(jsonPath("$.data.uploadUrl").value("https://uploads.example.com/signed"))
                .andExpect(jsonPath("$.data.expiresIn").value(300))
                .andReturn().getResponse().getContentAsString();

        String key = mapper.readTree(response).path("data").path("objectKey").stringValue();
        assertThat(key).matches("profile-uploads/" + member.getId() + "/[0-9a-f-]{36}\\.png");
        verify(storage).presignUpload(key, "image/png", Duration.ofMinutes(5));
    }

    @Test
    void rejectsMissingAuthenticationAndUnsupportedMediaType() throws Exception {
        mvc.perform(post(IMAGE_URL + "/presigned-url")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateProfileImageUploadRequest("portrait.png", "image/png"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        requestUpload(new CreateProfileImageUploadRequest("portrait.svg", "image/svg+xml"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));
        requestUpload(new CreateProfileImageUploadRequest("", "image/png"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
        mvc.perform(patch(IMAGE_URL).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new UpdateProfileImageRequest(uploadKey("png")))))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(storage);
    }

    @ParameterizedTest
    @CsvSource({"jpg,image/jpeg", "png,image/png", "webp,image/webp"})
    void publishesValidImageAndRemovesPreviouslyManagedImage(String extension, String mediaType) throws Exception {
        byte[] data = image(extension);
        given(storage.readUpload(uploadKey(extension), MAX_BYTES)).willReturn(Optional.of(data));

        String response = registerImage(uploadKey(extension))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PROFILE_IMAGE_UPDATED"))
                .andReturn().getResponse().getContentAsString();

        var key = ArgumentCaptor.forClass(String.class);
        verify(storage).publish(key.capture(), eq(mediaType), eq(data));
        assertThat(key.getValue()).matches("profiles/" + member.getId() + "/[0-9a-f-]{36}\\." + extension);
        assertThat(key.getValue()).isNotEqualTo(priorKey);
        String expectedUrl = BASE_URL + key.getValue();
        assertThat(mapper.readTree(response).path("data").path("profileImageUrl").stringValue()).isEqualTo(expectedUrl);
        mvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(jsonPath("$.data.profileImageUrl").value(expectedUrl));
        verify(storage).delete(priorKey);
    }

    @Test
    void rejectsFilesOutsideTheUsersUploadPath() throws Exception {
        assertInvalidImage("profile-uploads/" + (member.getId() + 1) + "/" + FILE_ID + ".png");
        assertInvalidImage(priorKey);
        verifyNoInteractions(storage);
    }

    @Test
    void retainsExistingImageWhenUploadIsMissingOversizedOrInvalid() throws Exception {
        String key = uploadKey("png");
        given(storage.readUpload(key, MAX_BYTES)).willReturn(Optional.empty());
        assertInvalidImage(key);
        given(storage.readUpload(key, MAX_BYTES)).willReturn(Optional.of(new byte[MAX_BYTES + 1]));
        assertInvalidImage(key);
        given(storage.readUpload(key, MAX_BYTES)).willReturn(Optional.of("not an image".getBytes(StandardCharsets.UTF_8)));
        assertInvalidImage(key);
        given(storage.readUpload(key, MAX_BYTES)).willReturn(Optional.of(image("jpg")));
        assertInvalidImage(key);
    }

    @Test
    void rollsBackTheNewImageWithoutDeletingThePreviousOne() throws Exception {
        byte[] data = image("png");
        given(storage.readUpload(uploadKey("png"), MAX_BYTES)).willReturn(Optional.of(data));

        transactionTemplate.executeWithoutResult(transaction -> {
            profileImageService.updateProfileImage(member.getId(), uploadKey("png"));
            transaction.setRollbackOnly();
        });

        var key = ArgumentCaptor.forClass(String.class);
        verify(storage).publish(key.capture(), eq("image/png"), eq(data));
        verify(storage).delete(key.getValue());
        assertThat(profileRepository.findById(profile.getId()).orElseThrow().getProfileImageUrl())
                .isEqualTo(BASE_URL + priorKey);
    }

    private ResultActions requestUpload(CreateProfileImageUploadRequest request) throws Exception {
        return mvc.perform(post(IMAGE_URL + "/presigned-url")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request)));
    }

    private ResultActions registerImage(String key) throws Exception {
        return mvc.perform(patch(IMAGE_URL)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new UpdateProfileImageRequest(key))));
    }

    private void assertInvalidImage(String key) throws Exception {
        registerImage(key).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PROFILE_IMAGE"));
        assertThat(profileRepository.findById(profile.getId()).orElseThrow().getProfileImageUrl())
                .isEqualTo(BASE_URL + priorKey);
    }

    private String uploadKey(String extension) {
        return "profile-uploads/" + member.getId() + "/" + FILE_ID + "." + extension;
    }

    private static byte[] image(String extension) throws IOException {
        if ("webp".equals(extension)) {
            return Base64.getDecoder().decode("UklGRhwAAABXRUJQVlA4TA8AAAAvAAAAAAcQ/Y/+ByKi/wEA");
        }
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), extension, output);
        return output.toByteArray();
    }
}
