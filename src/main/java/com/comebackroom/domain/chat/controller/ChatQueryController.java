package com.comebackroom.domain.chat.controller;

import com.comebackroom.domain.chat.dto.response.ChatListResponse;
import com.comebackroom.domain.chat.response.ChatSuccessCode;
import com.comebackroom.domain.chat.service.ChatQueryService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ChatQueryController {

    private final ChatQueryService chatQueryService;

    @GetMapping("/watching-rooms/{roomId}/chats")
    public ResponseEntity<ApiResponse<ChatListResponse>> getChats(
            @PathVariable Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam(defaultValue = "0") @Min(0) Long cursor,
            @RequestParam(defaultValue = "30") @Min(1) @Max(50) int size
            ) {
        ChatListResponse response = chatQueryService.getChats(roomId, principal.memberId(), cursor, size);
        return ApiResponse.success(ChatSuccessCode.CHAT_LIST_RETRIEVED, response);
    }
}
