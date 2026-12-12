package com.comebackroom.domain.chat.dto.message;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("CHAT payload 변환")
public class ChatActivityPayloadTest {

    @Test
    @DisplayName("JSON에서 Integer로 읽힌 memberId도 Long으로 변환한다")
    void convertIntegerMemberIdToLong() {
        // given: Consumer가 JSON을 Map으로 읽으면 작은 정수는 Integer가 된다
        Map<String, Object> payload = Map.of(
                "memberId", 7,
                "content", "여기 너무 좋다ㅠㅠ",
                "videoPositionSeconds", 138);

        // when
        ChatActivityPayload result = ChatActivityPayload.from(payload);

        // then
        assertThat(result).isEqualTo(new ChatActivityPayload(7L, "여기 너무 좋다ㅠㅠ", 138));
    }

    @Test
    @DisplayName("toMap은 Consumer와 약속한 세 개의 키로 Map을 만든다")
    void createMapWithAgreedKeys() {
        // given
        ChatActivityPayload payload = new ChatActivityPayload(7L, "여기 너무 좋다ㅠㅠ", 138);

        // when
        Map<String, Object> map = payload.toMap();

        // then
        assertThat(map).containsOnlyKeys("memberId", "content", "videoPositionSeconds");
    }

    @Test
    @DisplayName("toMap으로 만든 Map을 from으로 되돌리면 원래 값과 같다")
    void restoreSameValueFromToMap() {
        // given
        ChatActivityPayload original = new ChatActivityPayload(3_000_000_000L, "여기 너무 좋다ㅠㅠ", 0);

        // when
        ChatActivityPayload restored = ChatActivityPayload.from(original.toMap());

        // then
        assertThat(restored).isEqualTo(original);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("malformedPayloads")
    @DisplayName("필드가 없거나 다르면 IllegalArgumentException이 발생한다")
    void failWhenPayloadMalformed(String description, Map<String, Object> payload) {
        assertThatThrownBy(() -> ChatActivityPayload.from(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CHAT payload 형식이 올바르지 않습니다");
    }

    static Stream<Arguments> malformedPayloads() {
        return Stream.of(
                Arguments.of("payload가 null", null),
                Arguments.of("memberId 없음",
                        Map.of("content", "안녕", "videoPositionSeconds", 0)),
                Arguments.of("memberId가 문자열",
                        Map.of("memberId", "7", "content", "안녕", "videoPositionSeconds", 0)),
                Arguments.of("content가 숫자",
                        Map.of("memberId", 7, "content", 1, "videoPositionSeconds", 0)),
                Arguments.of("videoPositionSeconds가 문자열",
                        Map.of("memberId", 7, "content", "안녕", "videoPositionSeconds", "138"))
        );
    }
}
