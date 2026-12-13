package com.comebackroom.domain.report.calculator;

import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.report.dto.query.ReactionSecondCount;
import com.comebackroom.domain.report.dto.query.ReactionTypeCount;
import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.ReactionStatistic;
import com.comebackroom.domain.report.entity.TimelineBucket;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static com.comebackroom.domain.reaction.enums.ReactionType.CLAP;
import static com.comebackroom.domain.reaction.enums.ReactionType.FIRE;
import static com.comebackroom.domain.reaction.enums.ReactionType.HEART;
import static com.comebackroom.domain.reaction.enums.ReactionType.LAUGH;
import static com.comebackroom.domain.reaction.enums.ReactionType.SURPRISED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("리포트 리액션 통계 계산")
class ReactionReportCalculatorTest {

    private static final int VIDEO_65_SECONDS = 65;

    // 65초 영상, 리액션 20개 (GROUP BY reaction_type 결과 모양)
    private static final List<ReactionTypeCount> TYPE_COUNTS_65 = List.of(
            type(HEART, 9), type(LAUGH, 3), type(FIRE, 5), type(CLAP, 2), type(SURPRISED, 1));

    // 같은 리액션 20개 (GROUP BY video_position_seconds 결과 모양)
    private static final List<ReactionSecondCount> SECOND_COUNTS_65 = List.of(
            second(3, 1), second(7, 1),                                                   // 0~10: 2
            second(21, 1), second(22, 1), second(25, 2), second(27, 1), second(28, 1), second(29, 2), // 20~30: 8
            second(35, 1),                                                                // 30~40: 1
            second(40, 1), second(44, 1), second(48, 1), second(49, 1),                   // 40~50: 4
            second(60, 1), second(61, 1), second(62, 1), second(63, 1), second(64, 1));   // 60~65: 5

    // ===== analyze =====

    @Test
    @DisplayName("65초 영상과 리액션 20개로 계산한 모든 값이 손계산과 같다")
    void analyze_matchesHandCalculationFor65SecondVideo() {
        // when
        ReactionAnalysis analysis =
                ReactionReportCalculator.analyze(TYPE_COUNTS_65, SECOND_COUNTS_65, VIDEO_65_SECONDS);

        // then
        assertThat(analysis.totalReactionCount()).isEqualTo(20);
        assertThat(analysis.reactionStatistics()).containsExactly(
                new ReactionStatistic(HEART, 9),
                new ReactionStatistic(FIRE, 5),
                new ReactionStatistic(LAUGH, 3),
                new ReactionStatistic(CLAP, 2),
                new ReactionStatistic(SURPRISED, 1));
        assertThat(analysis.reactionTimeline()).containsExactly(
                new TimelineBucket(0, 10, 2),
                new TimelineBucket(10, 20, 0),
                new TimelineBucket(20, 30, 8),
                new TimelineBucket(30, 40, 1),
                new TimelineBucket(40, 50, 4),
                new TimelineBucket(50, 60, 0),
                new TimelineBucket(60, 65, 5));
        assertThat(analysis.popularScenes()).containsExactly(
                new PopularScene(1, 20, 30, 100),
                new PopularScene(2, 60, 65, 63),
                new PopularScene(3, 40, 50, 50));
    }

    @Test
    @DisplayName("리액션이 0개면 통계는 5종 모두 0, 타임라인은 0인 구간 7개, 인기 장면은 빈 목록이다")
    void analyze_zeroReactions() {
        // when
        ReactionAnalysis analysis = ReactionReportCalculator.analyze(List.of(), List.of(), VIDEO_65_SECONDS);

        // then
        assertThat(analysis.totalReactionCount()).isZero();
        assertThat(analysis.reactionStatistics()).hasSize(5)
                .extracting(ReactionStatistic::count).containsOnly(0);
        assertThat(analysis.reactionTimeline()).hasSize(7)
                .extracting(TimelineBucket::reactionCount).containsOnly(0);
        assertThat(analysis.popularScenes()).isEmpty();
    }

    // ===== statistics =====

    @Test
    @DisplayName("집계 결과에 없는 종류는 0개로 채워 5종 모두 반환한다")
    void statistics_fillsMissingTypesWithZero() {
        // when
        List<ReactionStatistic> statistics = ReactionReportCalculator.statistics(List.of(type(HEART, 4)));

        // then
        assertThat(statistics).containsExactly(
                new ReactionStatistic(HEART, 4),
                new ReactionStatistic(LAUGH, 0),
                new ReactionStatistic(SURPRISED, 0),
                new ReactionStatistic(FIRE, 0),
                new ReactionStatistic(CLAP, 0));
    }

    @Test
    @DisplayName("개수가 같으면 ReactionType에 선언된 순서로 정렬한다")
    void statistics_tieKeepsEnumOrder() {
        // given: 입력 순서와 상관없이 결과가 같아야 하므로 FIRE를 먼저 넣는다
        List<ReactionTypeCount> typeCounts = List.of(type(FIRE, 3), type(LAUGH, 3));

        // when
        List<ReactionStatistic> statistics = ReactionReportCalculator.statistics(typeCounts);

        // then
        assertThat(statistics).containsExactly(
                new ReactionStatistic(LAUGH, 3),
                new ReactionStatistic(FIRE, 3),
                new ReactionStatistic(HEART, 0),
                new ReactionStatistic(SURPRISED, 0),
                new ReactionStatistic(CLAP, 0));
    }

    // ===== timeline =====

    @Test
    @DisplayName("영상 길이가 10의 배수면 마지막 구간이 10초로 꽉 찬다")
    void timeline_exactMultipleOfTen() {
        // when
        List<TimelineBucket> timeline = ReactionReportCalculator.timeline(List.of(), 60);

        // then
        assertThat(timeline).hasSize(6);
        assertThat(timeline.getLast()).isEqualTo(new TimelineBucket(50, 60, 0));
    }

    @Test
    @DisplayName("10초보다 짧은 영상은 0초부터 영상 끝까지 구간 1개만 만든다")
    void timeline_shorterThanOneBucket() {
        // when
        List<TimelineBucket> timeline = ReactionReportCalculator.timeline(List.of(second(4, 2)), 5);

        // then
        assertThat(timeline).containsExactly(new TimelineBucket(0, 5, 2));
    }

    @Test
    @DisplayName("영상 범위를 벗어난 재생 위치는 마지막 구간에 더해 합계를 유지한다")
    void timeline_clampsOutOfRangePosition() {
        // given: 60초 영상에서 정상이라면 나올 수 없는 60초 위치
        List<ReactionSecondCount> secondCounts = List.of(second(60, 1));

        // when
        List<TimelineBucket> timeline = ReactionReportCalculator.timeline(secondCounts, 60);

        // then
        assertThat(timeline).extracting(TimelineBucket::reactionCount)
                .containsExactly(0, 0, 0, 0, 0, 1);
    }

    @ParameterizedTest(name = "영상 길이 {0}초")
    @ValueSource(ints = {0, -1})
    @DisplayName("영상 길이가 0 이하이면 IllegalArgumentException이 발생한다")
    void timeline_rejectsNonPositiveDuration(int videoDurationSeconds) {
        assertThatThrownBy(() -> ReactionReportCalculator.timeline(List.of(), videoDurationSeconds))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("영상 길이");
    }

    // ===== popularScenes =====

    @Test
    @DisplayName("리액션 수가 같은 구간은 앞 구간을 더 높은 순위로 둔다")
    void popularScenes_tiePrefersEarlierBucket() {
        // given: 0~10초와 20~30초가 4개로 같음
        List<TimelineBucket> timeline = List.of(
                new TimelineBucket(0, 10, 4),
                new TimelineBucket(10, 20, 2),
                new TimelineBucket(20, 30, 4));

        // when
        List<PopularScene> scenes = ReactionReportCalculator.popularScenes(timeline);

        // then
        assertThat(scenes).containsExactly(
                new PopularScene(1, 0, 10, 100),
                new PopularScene(2, 20, 30, 100),
                new PopularScene(3, 10, 20, 50));
    }

    @Test
    @DisplayName("리액션이 있는 구간이 3개보다 적으면 있는 만큼만 반환하고 0개 구간은 넣지 않는다")
    void popularScenes_fewerThanThreeNonEmptyBuckets() {
        // given
        List<TimelineBucket> timeline = List.of(
                new TimelineBucket(0, 10, 0),
                new TimelineBucket(10, 20, 6),
                new TimelineBucket(20, 30, 0));

        // when
        List<PopularScene> scenes = ReactionReportCalculator.popularScenes(timeline);

        // then
        assertThat(scenes).containsExactly(new PopularScene(1, 10, 20, 100));
    }

    private static ReactionTypeCount type(ReactionType reactionType, long count) {
        return new ReactionTypeCount(reactionType, count);
    }

    private static ReactionSecondCount second(int videoPositionSeconds, long count) {
        return new ReactionSecondCount(videoPositionSeconds, count);
    }
}
