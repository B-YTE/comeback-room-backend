package com.comebackroom.domain.notification.controller;

import com.comebackroom.domain.notification.dto.response.NotificationListResponse;
import com.comebackroom.domain.notification.dto.response.NotificationReadAllResponse;
import com.comebackroom.domain.notification.dto.response.NotificationReadResponse;
import com.comebackroom.domain.notification.response.NotificationSuccessCode;
import com.comebackroom.domain.notification.service.NotificationService;
import com.comebackroom.domain.notification.sse.NotificationSseService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationSseService notificationSseService;

    @GetMapping
    public ResponseEntity<ApiResponse<NotificationListResponse>> getNotifications(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "5") @Min(1) @Max(50) int size
            ) {
        NotificationListResponse response =
                notificationService.getNotifications(principal.memberId(), page, size);
        return ApiResponse.success(NotificationSuccessCode.NOTIFICATION_LIST_RETRIEVED, response);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter connect(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestHeader(value = "Last-Event-ID", required = false) Long lastEventIdHeader,
            @RequestParam(value = "lastEventId", required = false) Long lastEventIdParam
    ) {
        Long lastEventId = (lastEventIdHeader != null) ? lastEventIdHeader : lastEventIdParam;
        return notificationSseService.connect(principal.memberId(), lastEventId);
    }

    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<NotificationReadResponse>> readNotification(
            @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable Long notificationId
    ) {
        NotificationReadResponse response =
                notificationService.readNotification(principal.memberId(), notificationId);
        return ApiResponse.success(NotificationSuccessCode.NOTIFICATION_READ, response);
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<NotificationReadAllResponse>> readAllNotifications(
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        NotificationReadAllResponse response =
                notificationService.readAllNotifications(principal.memberId());
        return ApiResponse.success(NotificationSuccessCode.ALL_NOTIFICATIONS_READ, response);
    }
}
