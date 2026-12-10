package com.comebackroom.domain.notification.dto.response;

public record NotificationSubscriptionResponse(
        Long roomId,
        boolean subscribed
) {
    public static NotificationSubscriptionResponse of(Long roomId, boolean subscribed) {
        return new NotificationSubscriptionResponse(roomId, subscribed);
    }
}
