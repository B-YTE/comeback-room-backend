package com.comebackroom.domain.chat.dto.response;

import com.comebackroom.domain.chat.dto.query.ChatRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

@DisplayName("채팅 목록 응답")
class ChatListResponseTest {
    private static final Long HOST_ID = 1000L;
    private static final Long GUEST_ID = 2000L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 12, 21, 0);

    @Test
    @DisplayName("size보다 1개 더 조회되면 마지막 행은 빼고 hasNext와 nextCursor를 채운다")
    void of_hasNextWhenRowsExceedSize() {
        // given
        List<ChatRow> rows = List.of(row(113L, GUEST_ID), row(118L, HOST_ID), row(121L, GUEST_ID));

        // when
        ChatListResponse response = ChatListResponse.of(rows, 2, HOST_ID);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L, 118L);
        assertThat(response.hasNext()).isTrue();
        assertThat(response.nextCursor()).isEqualTo(118L);
    }

    @Test
    @DisplayName("조회 결과가 size와 같으면 hasNext는 false이고 nextCursor는 null이다")
    void of_noNextWhenRowsEqualSize() {
        // given
        List<ChatRow> rows = List.of(row(113L, GUEST_ID), row(118L, HOST_ID));

        // when
        ChatListResponse response = ChatListResponse.of(rows, 2, HOST_ID);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L, 118L);
        assertThat(response.hasNext()).isFalse();
        assertThat(response.nextCursor()).isNull();
    }

    @Test
    @DisplayName("조회 결과가 없으면 빈 목록을 돌려준다")
    void of_emptyRows() {
        // when
        ChatListResponse response = ChatListResponse.of(List.of(), 2, HOST_ID);

        // then
        assertThat(response.messages()).isEmpty();
        assertThat(response.hasNext()).isFalse();
        assertThat(response.nextCursor()).isNull();
    }

    @Test
    @DisplayName("방장이 보낸 채팅만 isHost가 true다")
    void of_marksOnlyHostChatsAsHost() {
        // given: 손님 채팅, 방장 채팅 순서
        List<ChatRow> rows = List.of(row(113L, GUEST_ID), row(118L, HOST_ID));

        // when
        ChatListResponse response = ChatListResponse.of(rows, 10, HOST_ID);

        // then
        assertThat(response.messages())
                .extracting(message -> message.sender().isHost())
                .containsExactly(false, true);
    }

    @Test
    @DisplayName("행의 값을 실시간 채팅과 같은 응답 모양으로 옮긴다")
    void of_mapsRowToMessageResponse() {
        // given: 값이 모두 다른 행 1개
        ChatRow row = new ChatRow(113L, HOST_ID, "사자", "https://cdn.example.com/lion.png",
                "와 무대 미쳤다", 138, CREATED_AT);

        // when
        ChatMessageResponse message = ChatListResponse.of(List.of(row), 10, HOST_ID)
                .messages().getFirst();

        // then
        assertAll(
                () -> assertThat(message.chatId()).isEqualTo(113L),
                () -> assertThat(message.sender().memberId()).isEqualTo(HOST_ID),
                () -> assertThat(message.sender().nickname()).isEqualTo("사자"),
                () -> assertThat(message.sender().profileImageUrl()).isEqualTo("https://cdn.example.com/lion.png"),
                () -> assertThat(message.sender().isHost()).isTrue(),
                () -> assertThat(message.content()).isEqualTo("와 무대 미쳤다"),
                () -> assertThat(message.videoPositionSecond()).isEqualTo(138),
                () -> assertThat(message.createdAt()).isEqualTo(CREATED_AT)
        );
    }

    private ChatRow row(Long chatId, Long senderId) {
        return new ChatRow(chatId, senderId, "닉네임" + senderId, null, "채팅 " + chatId, 0, CREATED_AT);
    }
}
