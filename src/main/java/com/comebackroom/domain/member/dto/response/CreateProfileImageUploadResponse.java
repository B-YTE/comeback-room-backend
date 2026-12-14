package com.comebackroom.domain.member.dto.response;

public record CreateProfileImageUploadResponse(String uploadUrl, String objectKey, long expiresIn) {
}
