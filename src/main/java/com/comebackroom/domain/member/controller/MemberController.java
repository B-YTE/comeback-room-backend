package com.comebackroom.domain.member.controller;

import com.comebackroom.domain.member.response.MemberSuccessCode;
import com.comebackroom.domain.member.service.MemberService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import com.comebackroom.global.security.refresh.RefreshTokenCookieProvider;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;
    private final RefreshTokenCookieProvider refreshTokenCookieProvider;

    @DeleteMapping("/api/v1/members/me")
    public ResponseEntity<ApiResponse<Void>> withdrawMember(
            @AuthenticationPrincipal MemberPrincipal principal,
            HttpServletResponse response
    ) {
        memberService.withdrawMember(principal.memberId());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshTokenCookieProvider.deleteCookie().toString());
        return ApiResponse.success(MemberSuccessCode.MEMBER_DELETED);
    }
}
