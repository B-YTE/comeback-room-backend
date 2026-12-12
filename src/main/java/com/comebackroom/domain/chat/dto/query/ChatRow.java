package com.comebackroom.domain.chat.dto.query;

import java.time.LocalDateTime;

// 채팅 목록 조회 쿼리의 결과 한 행
public record ChatRow(
        Long chatId,
        Long senderId,
        String senderNickname,
        String senderProfileImageUrl,
        String content,
        Integer videoPositionSeconds,
        LocalDateTime createdAt
) {
}
