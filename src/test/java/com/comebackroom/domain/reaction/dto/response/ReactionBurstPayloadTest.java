package com.comebackroom.domain.reaction.dto.response;

import com.comebackroom.domain.reaction.enums.ReactionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static com.comebackroom.domain.reaction.enums.ReactionType.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("REACTION_BURST payload")
public class ReactionBurstPayloadTest {

    @Test
    @DisplayName("들어오지 않은 종류는 0으로 채워 5종을 모두 담는다")
    void fillMissingTypesWithZero() {
        // when
        ReactionBurstPayload payload = ReactionBurstPayload.from(Map.of(HEART, 2, FIRE, 1));

        // then
        assertThat(payload.counts())
                .isEqualTo(Map.of(HEART, 2, LAUGH, 0, SURPRISED, 0, FIRE, 1, CLAP, 0));
    }

    @Test
    @DisplayName("종류는 enum 선언 순서로 담긴다")
    void keepDeclarationOrder() {
        // when
        ReactionBurstPayload payload = ReactionBurstPayload.from(Map.of(CLAP, 1));

        // then
        assertThat(payload.counts().keySet()).containsExactly(HEART, LAUGH, SURPRISED, FIRE, CLAP);
    }

    @Test
    @DisplayName("만든 뒤에는 개수를 바꿀 수 없다")
    void countsAreUnmodifiable() {
        // given
        ReactionBurstPayload payload = ReactionBurstPayload.from(Map.of(HEART, 1));

        // when & then
        assertThatThrownBy(() -> payload.counts().put(HEART, 100))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("원본 맵을 나중에 바꿔도 payload의 개수는 바뀌지 않는다")
    void notAffectedByLaterChangesToSource() {
        // given
        EnumMap<ReactionType, Integer> source = new EnumMap<>(Map.of(HEART, 1));
        ReactionBurstPayload payload = ReactionBurstPayload.from(source);

        // when
        source.put(HEART, 99);

        // then: from이 새 EnumMap에 값을 복사했기 때문
        assertThat(payload.counts().get(HEART)).isEqualTo(1);
    }
}
