package com.comebackroom.domain.watchingroom.youtube;

public record VideoInfo(
        String title,
        String thumbnailUrl,
        int durationSeconds
) {
}
