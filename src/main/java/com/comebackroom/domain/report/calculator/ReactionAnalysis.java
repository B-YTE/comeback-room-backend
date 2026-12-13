package com.comebackroom.domain.report.calculator;

import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.ReactionStatistic;
import com.comebackroom.domain.report.entity.TimelineBucket;

import java.util.List;

public record ReactionAnalysis(
        int totalReactionCount,
        List<ReactionStatistic> reactionStatistics,
        List<PopularScene> popularScenes,
        List<TimelineBucket> reactionTimeline
) {
}
