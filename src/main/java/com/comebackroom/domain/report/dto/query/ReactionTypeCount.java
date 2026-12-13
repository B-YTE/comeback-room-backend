package com.comebackroom.domain.report.dto.query;

import com.comebackroom.domain.reaction.enums.ReactionType;

public record ReactionTypeCount(
        ReactionType reactionType,
        Long count
) {
}
