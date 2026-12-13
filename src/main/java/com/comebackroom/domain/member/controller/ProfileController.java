package com.comebackroom.domain.member.controller;

import com.comebackroom.domain.member.dto.request.UpdateNicknameRequest;
import com.comebackroom.domain.member.dto.response.GetMyProfileResponse;
import com.comebackroom.domain.member.dto.response.UpdateNicknameResponse;
import com.comebackroom.domain.member.response.ProfileSuccessCode;
import com.comebackroom.domain.member.service.ProfileService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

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
}
