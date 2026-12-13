package com.comebackroom.domain.report.entity;

import com.comebackroom.domain.reaction.enums.ReactionType;

public record ReactionStatistic(
        ReactionType reactionType,
        int count
) {
}
