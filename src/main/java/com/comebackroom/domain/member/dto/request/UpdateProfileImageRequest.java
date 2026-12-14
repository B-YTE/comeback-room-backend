package com.comebackroom.domain.member.dto.request;

import jakarta.validation.constraints.NotBlank;

public record UpdateProfileImageRequest(@NotBlank String objectKey) {
}
