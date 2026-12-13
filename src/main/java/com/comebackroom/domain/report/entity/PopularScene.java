package com.comebackroom.domain.report.entity;

public record PopularScene(
        int rank,
        int startSecond,
        int endSecond,
        int score
) {
}