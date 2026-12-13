package com.comebackroom.domain.reaction.handler;

import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.global.config.TimeZoneConfig;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("REACTION 처리기")
public class ReactionActivityHandlerTest {

    private static final String MESSAGE_ID = "3f2a9c1e-0000-4000-8000-000000000001";
    private static final Long ROOM_ID = 15L;
    private static final Long MEMBER_ID = 7L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 22, 32, 19);

    @Mock
    private ReactionRepository reactionRepository;
    private ReactionActivityHandler reactionActivityHandler;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(
                NOW.atZone(TimeZoneConfig.APPLICATION_ZONE_ID).toInstant(), TimeZoneConfig.APPLICATION_ZONE_ID);
        reactionActivityHandler = new ReactionActivityHandler(reactionRepository, fixedClock);
    }

    @Test
    @DisplayName("REACTION 타입을 처리한다")
    void supportReactionType() {
        assertThat(reactionActivityHandler.supportedType()).isEqualTo(RoomActivityType.REACTION);
    }

    @Test
    @DisplayName("메시지의 messageId, 방, 회원, 종류, 재생 위치와 지금 시각으로 저장한다")
    void insertWithMessageValues() {
        // given: 정확히 이 값들로 불릴 때만 1을 돌려주도록 설정한다 (값이 다르면 엄격 모드가 바로 알려 준다)
        given(reactionRepository.insertIfAbsent(MESSAGE_ID, ROOM_ID, MEMBER_ID, "HEART", 138, NOW))
                .willReturn(1);

        // when
        reactionActivityHandler.handle(validMessage());

        // then
        verify(reactionRepository).insertIfAbsent(MESSAGE_ID, ROOM_ID, MEMBER_ID, "HEART", 138, NOW);
    }

    @Test
    @DisplayName("이미 저장된 메시지라 0행이 삽입돼도 예외 없이 끝난다")
    void finishWithoutErrorWhenAlreadySaved() {
        // given
        given(reactionRepository.insertIfAbsent(any(), any(), any(), any(), anyInt(), any()))
                .willReturn(0);

        // when & then
        assertThatCode(() -> reactionActivityHandler.handle(validMessage()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("payload 형식이 깨졌으면 IllegalArgumentException이 발생하고 저장하지 않는다")
    void failWhenPayloadMalformed() {
        // given: RoomActivityKafkaIntegrationTest가 순서 확인용으로 보내는 것과 같은 모양
        RoomActivityMessage message = reactionMessage(Map.of("seq", 1));

        // when & then
        assertThatThrownBy(() -> reactionActivityHandler.handle(message))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(reactionRepository);
    }

    @Test
    @DisplayName("모르는 리액션 종류면 IllegalArgumentException이 발생하고 저장하지 않는다")
    void failWhenReactionTypeUnknown() {
        // given
        RoomActivityMessage message = reactionMessage(Map.of(
                "memberId", MEMBER_ID, "reactionType", "ANGRY", "videoPositionSeconds", 138));

        // when & then
        assertThatThrownBy(() -> reactionActivityHandler.handle(message))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(reactionRepository);
    }

    @Test
    @DisplayName("저장 중 DB 예외가 나면 잡지 않고 그대로 던진다")
    void propagateDatabaseException() {
        // given
        given(reactionRepository.insertIfAbsent(any(), any(), any(), any(), anyInt(), any()))
                .willThrow(new DataIntegrityViolationException("fk_reactions_room"));

        // when & then: 그대로 던져야 에러 핸들러가 재시도하고, 끝내 실패하면 DLT로 보낸다
        assertThatThrownBy(() -> reactionActivityHandler.handle(validMessage()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private RoomActivityMessage validMessage() {
        return reactionMessage(Map.of(
                "memberId", MEMBER_ID, "reactionType", "HEART", "videoPositionSeconds", 138));
    }

    // messageId와 시각을 고정하려고 of() 대신 생성자를 쓴다
    private RoomActivityMessage reactionMessage(Map<String, Object> payload) {
        return new RoomActivityMessage(MESSAGE_ID, ROOM_ID, RoomActivityType.REACTION,
                Instant.parse("2026-12-12T13:32:18Z"), payload);
    }
}
