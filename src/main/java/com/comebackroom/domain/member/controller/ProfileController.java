package com.comebackroom.domain.member.controller;

import com.comebackroom.domain.member.dto.request.CreateProfileImageUploadRequest;
import com.comebackroom.domain.member.dto.request.UpdateNicknameRequest;
import com.comebackroom.domain.member.dto.request.UpdateProfileImageRequest;
import com.comebackroom.domain.member.dto.response.CreateProfileImageUploadResponse;
import com.comebackroom.domain.member.dto.response.GetMyProfileResponse;
import com.comebackroom.domain.member.dto.response.UpdateNicknameResponse;
import com.comebackroom.domain.member.dto.response.UpdateProfileImageResponse;
import com.comebackroom.domain.member.response.ProfileSuccessCode;
import com.comebackroom.domain.member.service.ProfileImageService;
import com.comebackroom.domain.member.service.ProfileService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;
    private final ProfileImageService profileImageService;

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<GetMyProfileResponse>> getMyProfile(
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        GetMyProfileResponse response = profileService.getMyProfile(principal.memberId());
        return ApiResponse.success(ProfileSuccessCode.PROFILE_FOUND, response);
    }

    @PatchMapping("/me/nickname")
    public ResponseEntity<ApiResponse<UpdateNicknameResponse>> updateNickname(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestBody UpdateNicknameRequest request
    ) {
        UpdateNicknameResponse response = profileService.updateNickname(principal.memberId(), request.nickname());
        return ApiResponse.success(ProfileSuccessCode.NICKNAME_UPDATED, response);
    }

    @PostMapping("/me/profile-image/presigned-url")
    public ResponseEntity<ApiResponse<CreateProfileImageUploadResponse>> createProfileImageUpload(
            @AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody CreateProfileImageUploadRequest request
    ) {
        return ApiResponse.success(ProfileSuccessCode.PRESIGNED_URL_CREATED,
                profileImageService.createUpload(principal.memberId(), request.contentType()));
    }

    @PatchMapping("/me/profile-image")
    public ResponseEntity<ApiResponse<UpdateProfileImageResponse>> updateProfileImage(
            @AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody UpdateProfileImageRequest request
    ) {
        return ApiResponse.success(ProfileSuccessCode.PROFILE_IMAGE_UPDATED,
                profileImageService.updateProfileImage(principal.memberId(), request.objectKey()));
    }
}
