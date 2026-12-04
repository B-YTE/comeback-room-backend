package com.comebackroom.domain.notification.controller;

import com.comebackroom.domain.notification.dto.response.NotificationSubscriptionResponse;
import com.comebackroom.domain.notification.response.NotificationSubscriptionSuccessCode;
import com.comebackroom.domain.notification.service.NotificationSubscriptionService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/watching-rooms/{roomId}/notification-subscription")
@RequiredArgsConstructor
public class NotificationSubscriptionController {

    private final NotificationSubscriptionService notificationSubscriptionService;

    @PostMapping
    public ResponseEntity<ApiResponse<NotificationSubscriptionResponse>> subscribe(
            @PathVariable Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal
            ) {
        NotificationSubscriptionResponse response =
                notificationSubscriptionService.subscribe(roomId, principal.memberId());
        return ApiResponse.success(NotificationSubscriptionSuccessCode.NOTIFICATION_SUBSCRIBED, response);
    }
}
