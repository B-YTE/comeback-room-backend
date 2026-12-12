package com.comebackroom.domain.chat.dto.response;

import java.time.LocalDateTime;

public record ChatMessagePayload(
        Long chatId,
        Sender sender,
        String content,
        Integer videoPositionSecond,
        LocalDateTime createdAt
) {

    public record Sender(
       Long memberId,
       String nickname,
       String profileImageUrl,
       boolean isHost
    ) {}
}
