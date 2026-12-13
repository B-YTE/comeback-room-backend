package com.comebackroom.domain.reaction.ratelimit;

public enum ReactionRateLimitResult {
    ALLOWED, // 통과
    REJECTED_WITH_ERROR, // 거절. 최근 1초 안에 오류를 보낸 적이 없어서 이번에 오류를 보낸다
    REJECTED_SILENTLY // 거절. 최근 1초 안에 이미 오류를 보냈으므로 조용히 버린다
}
