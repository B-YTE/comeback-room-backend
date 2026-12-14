package com.comebackroom.domain.auth.controller;

import com.comebackroom.domain.auth.dto.IssuedTokenResult;
import com.comebackroom.domain.auth.dto.request.GoogleSignUpRequest;
import com.comebackroom.domain.auth.dto.response.LoginResponse;
import com.comebackroom.domain.auth.response.AuthSuccessCode;
import com.comebackroom.domain.auth.service.GoogleAuthService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.refresh.RefreshTokenCookieProvider;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class GoogleAuthController {

    private final GoogleAuthService googleAuthService;
    private final RefreshTokenCookieProvider cookieProvider;

    @PostMapping("/api/v1/auth/google/sign-up")
    public ResponseEntity<ApiResponse<LoginResponse>> signUp(
            @Valid @RequestBody GoogleSignUpRequest request, HttpServletResponse response
    ) {
        IssuedTokenResult tokens = googleAuthService.signUp(request);
        response.addHeader(HttpHeaders.SET_COOKIE, cookieProvider.createCookie(tokens.refreshToken()).toString());
        return ApiResponse.success(AuthSuccessCode.MEMBER_CREATED, new LoginResponse(tokens.accessToken()));
    }
}
