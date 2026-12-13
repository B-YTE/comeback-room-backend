package com.comebackroom.domain.auth.dto.request;

public record ResetPasswordRequest(
        String verificationToken,
        String newPassword,
        String newPasswordConfirm
) {
}
