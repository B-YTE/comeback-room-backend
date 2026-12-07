package com.comebackroom.domain.notification.controller;

import com.comebackroom.domain.notification.dto.response.NotificationListResponse;
import com.comebackroom.domain.notification.response.NotificationSuccessCode;
import com.comebackroom.domain.notification.service.NotificationService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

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
}
