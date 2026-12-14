package com.comebackroom.domain.auth.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record GoogleSignUpRequest(
        @NotBlank String signupToken,
        @NotBlank String nickname,
        @NotNull @AssertTrue Boolean termsAgreed,
        @NotNull @AssertTrue Boolean privacyAgreed
) {
}
