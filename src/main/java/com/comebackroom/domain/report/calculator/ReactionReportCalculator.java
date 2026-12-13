package com.comebackroom.domain.report.calculator;

import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.report.dto.query.ReactionSecondCount;
import com.comebackroom.domain.report.dto.query.ReactionTypeCount;
import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.ReactionStatistic;
import com.comebackroom.domain.report.entity.TimelineBucket;

import java.util.*;

// DB 집계 결과로 리포트의 리액션 통계를 계산한다
public final class ReactionReportCalculator {

    static final int BUCKET_SECONDS = 10;
    static final int POPULAR_SCENE_LIMIT = 3;

    private ReactionReportCalculator() {
    }

    public static ReactionAnalysis analyze(List<ReactionTypeCount> typeCounts,
                                            List<ReactionSecondCount> secondCounts,
                                            int videoDurationSeconds) {
        List<ReactionStatistic> statistics = statistics(typeCounts);
        List<TimelineBucket> timeline = timeline(secondCounts, videoDurationSeconds);
        int totalReactionCount = statistics.stream().mapToInt(ReactionStatistic::count).sum();
        return new ReactionAnalysis(totalReactionCount, statistics, popularScenes(timeline), timeline);
    }

    static List<ReactionStatistic> statistics(List<ReactionTypeCount> typeCounts) {
        Map<ReactionType, Long> countByType = new EnumMap<>(ReactionType.class);
        for (ReactionTypeCount typeCount : typeCounts) {
            countByType.merge(typeCount.reactionType(), typeCount.count(), Long::sum);
        }
        return Arrays.stream(ReactionType.values())
                .map(type -> new ReactionStatistic(type, Math.toIntExact(countByType.getOrDefault(type, 0L))))
                .sorted(Comparator.comparingInt(ReactionStatistic::count).reversed()
                        .thenComparing(ReactionStatistic::reactionType))
                .toList();
    }

    // 0초부터 영상 끝까지 10초 구간을 모두 만든다
    static List<TimelineBucket> timeline(List<ReactionSecondCount> secondCounts, int videoDurationSeconds) {
        if (videoDurationSeconds <= 0) {
            throw new IllegalArgumentException(
                    "영상 길이는 1초 이상이어야 합니다. videoDurationSeconds=" + videoDurationSeconds);
        }
        int bucketCount = (videoDurationSeconds + BUCKET_SECONDS - 1) / BUCKET_SECONDS;
        long[] counts = new long[bucketCount];
        for (ReactionSecondCount secondCount : secondCounts) {
            // 영상 범위를 벗어난 위치는 가장 가까운 구간에 넣어 합계를 맞춘다
            int index = Math.clamp(secondCount.videoPositionSeconds() / BUCKET_SECONDS, 0, bucketCount - 1);
            counts[index] += secondCount.count();
        }

        List<TimelineBucket> buckets = new ArrayList<>(bucketCount);
        for (int i = 0; i < bucketCount; i++) {
            int startSecond = i * BUCKET_SECONDS;
            int endSecond = Math.min(startSecond + BUCKET_SECONDS, videoDurationSeconds);
            buckets.add(new TimelineBucket(startSecond, endSecond, Math.toIntExact(counts[i])));
        }
        return buckets;
    }

    // 리액션이 있는 구간 중 상위 3개. 같으면 앞 구간 먼저. score = 구간 수 / 1위 구간 수 × 100 (반올림)
    static List<PopularScene> popularScenes(List<TimelineBucket> timeline) {
        List<TimelineBucket> ranked = timeline.stream()
                .filter(bucket -> bucket.reactionCount() > 0)
                .sorted(Comparator.comparingInt(TimelineBucket::reactionCount).reversed()
                        .thenComparingInt(TimelineBucket::startSecond))
                .limit(POPULAR_SCENE_LIMIT)
                .toList();
        if (ranked.isEmpty()) {
            return List.of();
        }

        int topCount = ranked.getFirst().reactionCount();
        List<PopularScene> scenes = new ArrayList<>(ranked.size());
        for (int i = 0; i < ranked.size(); i++) {
            TimelineBucket bucket = ranked.get(i);
            scenes.add(new PopularScene(i + 1, bucket.startSecond(), bucket.endSecond(),
                    score(bucket.reactionCount(), topCount)));
        }
        return scenes;
    }

    private static int score(int count, int topCount) {
        return (int) Math.round(count * 100.0 / topCount);
    }

}
