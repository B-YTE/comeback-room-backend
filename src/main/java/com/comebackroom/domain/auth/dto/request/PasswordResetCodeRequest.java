package com.comebackroom.domain.auth.dto.request;

public record PasswordResetCodeRequest(String loginId, String email) {
}
