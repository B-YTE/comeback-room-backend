package com.comebackroom.domain.reaction.dto.message;

import com.comebackroom.domain.reaction.enums.ReactionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("REACTION payload 변환")
class ReactionActivityPayloadTest {

    @Test
    @DisplayName("toMap은 Consumer와 약속한 세 개의 키로 Map을 만든다")
    void createMapWithAgreedKeys() {
        // given
        ReactionActivityPayload payload = new ReactionActivityPayload(7L, ReactionType.HEART, 138);

        // when
        Map<String, Object> map = payload.toMap();

        // then
        assertThat(map).containsOnlyKeys("memberId", "reactionType", "videoPositionSeconds");
    }

    @Test
    @DisplayName("toMap은 리액션 종류를 enum 이름(String)으로 넣는다")
    void createMapWithEnumName() {
        // given
        ReactionActivityPayload payload = new ReactionActivityPayload(7L, ReactionType.HEART, 138);

        // when
        Map<String, Object> map = payload.toMap();

        // then: Consumer가 JSON에서 읽는 값도 String이라 양쪽 모양이 같아야 한다
        assertThat(map.get("reactionType")).isEqualTo("HEART");
    }

    @Test
    @DisplayName("JSON에서 Integer로 읽힌 memberId도 Long으로 변환한다")
    void convertIntegerMemberIdToLong() {
        // given: Consumer가 JSON을 Map으로 읽으면 작은 정수는 Integer가 된다
        Map<String, Object> payload = Map.of(
                "memberId", 7,
                "reactionType", "HEART",
                "videoPositionSeconds", 138);

        // when
        ReactionActivityPayload result = ReactionActivityPayload.from(payload);

        // then
        assertThat(result).isEqualTo(new ReactionActivityPayload(7L, ReactionType.HEART, 138));
    }

    @Test
    @DisplayName("toMap으로 만든 Map을 from으로 되돌리면 원래 값과 같다")
    void restoreSameValueFromToMap() {
        // given: int 범위를 넘는 memberId와 재생 위치 0
        ReactionActivityPayload original = new ReactionActivityPayload(3_000_000_000L, ReactionType.SURPRISED, 0);

        // when
        ReactionActivityPayload restored = ReactionActivityPayload.from(original.toMap());

        // then
        assertThat(restored).isEqualTo(original);
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"ANGRY", "heart", ""})
    @DisplayName("모르는 리액션 이름이면 IllegalArgumentException이 발생한다")
    void failWhenReactionTypeUnknown(String reactionType) {
        // given
        Map<String, Object> payload = Map.of(
                "memberId", 7,
                "reactionType", reactionType,
                "videoPositionSeconds", 138);

        // when & then: 메시지는 Enum.valueOf가 만든 "No enum constant ..."라서 타입만 확인한다
        assertThatThrownBy(() -> ReactionActivityPayload.from(payload))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("malformedPayloads")
    @DisplayName("필드가 없거나 타입이 다르면 IllegalArgumentException이 발생한다")
    void failWhenPayloadMalformed(String description, Map<String, Object> payload) {
        assertThatThrownBy(() -> ReactionActivityPayload.from(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("REACTION payload 형식이 올바르지 않습니다");
    }

    static Stream<Arguments> malformedPayloads() {
        return Stream.of(
                Arguments.of("payload가 null", null),
                Arguments.of("memberId 없음",
                        Map.of("reactionType", "HEART", "videoPositionSeconds", 0)),
                Arguments.of("memberId가 문자열",
                        Map.of("memberId", "7", "reactionType", "HEART", "videoPositionSeconds", 0)),
                Arguments.of("reactionType 없음",
                        Map.of("memberId", 7, "videoPositionSeconds", 0)),
                Arguments.of("reactionType이 숫자",
                        Map.of("memberId", 7, "reactionType", 1, "videoPositionSeconds", 0)),
                Arguments.of("videoPositionSeconds가 문자열",
                        Map.of("memberId", 7, "reactionType", "HEART", "videoPositionSeconds", "138"))
        );
    }
}