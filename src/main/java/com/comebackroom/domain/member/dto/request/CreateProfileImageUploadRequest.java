package com.comebackroom.domain.member.dto.request;

import jakarta.validation.constraints.NotBlank;

public record CreateProfileImageUploadRequest(@NotBlank String fileName, @NotBlank String contentType) {
}
