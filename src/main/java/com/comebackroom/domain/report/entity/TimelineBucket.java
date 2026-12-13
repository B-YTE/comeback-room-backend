package com.comebackroom.domain.report.entity;

public record TimelineBucket(
        int startSecond,
        int endSecond,
        int reactionCount
) {
}
