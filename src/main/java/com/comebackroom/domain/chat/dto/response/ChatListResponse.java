package com.comebackroom.domain.chat.dto.response;

import com.comebackroom.domain.chat.dto.query.ChatRow;

import java.util.List;

public record ChatListResponse(
        List<ChatMessageResponse> messages,
        boolean hasNext,
        Long nextCursor
) {

    public static ChatListResponse of(List<ChatRow> rows, int size, Long hostId) {
        boolean hasNext = rows.size() > size;
        List<ChatRow> pageRows = hasNext ? rows.subList(0, size) : rows;

        List<ChatMessageResponse> messages = pageRows.stream()
                .map(row -> ChatMessageResponse.of(row, row.senderId().equals(hostId)))
                .toList();

        Long nextCursor = hasNext ? rows.get(size - 1).chatId() : null;
        return new ChatListResponse(messages, hasNext, nextCursor);
    }
}
