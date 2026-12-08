package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.notification.dto.response.NotificationResponse;

// 커밋 뒤 SSE로 보낼 대상
public record CreatedNotification(
        Long memberId,
        NotificationResponse notification
) {
}
