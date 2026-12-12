package com.comebackroom.domain.member.dto.response;

public record GetMyProfileResponse(
        String nickname,
        String profileImageUrl
) {
}
