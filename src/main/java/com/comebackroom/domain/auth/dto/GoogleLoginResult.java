package com.comebackroom.domain.auth.dto;

public record GoogleLoginResult(IssuedTokenResult session, String signupToken) {
}
