package com.comebackroom.domain.watchingroom.controller;

import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.WatchingRoomListRequest;
import com.comebackroom.domain.watchingroom.dto.response.*;
import com.comebackroom.domain.watchingroom.response.WatchingRoomSuccessCode;
import com.comebackroom.domain.watchingroom.service.WatchingRoomService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class WatchingRoomController {

    private final WatchingRoomService roomService;

    // 시청방 참가
    @PostMapping("/watching-rooms/{roomId}/participants")
    public ResponseEntity<ApiResponse<JoinWatchingRoomResponse>> joinRoom(
            @PathVariable(name = "roomId") Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestBody @Valid JoinWatchingRoomRequest request
            ) {
        JoinWatchingRoomResponse response = roomService.joinRoom(
                roomId, principal.memberId(), request
        );

        return ApiResponse.success(
                WatchingRoomSuccessCode.WATCHING_ROOM_JOINED, response
        );
    }

    // 시청방 나가기
    @DeleteMapping("/watching-rooms/{roomId}/participants")
    public ResponseEntity<ApiResponse<Void>> leaveRoom(
            @PathVariable(name = "roomId") Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam @NotBlank @Size(max = 36) String tabId
    ) {
        roomService.leaveRoom(roomId, principal.memberId(), tabId);

        return ApiResponse.success(WatchingRoomSuccessCode.WATCHING_ROOM_LEFT);
    }

    // 인기 시청방 목록 조회
    @GetMapping("/watching-rooms/popular")
    public ResponseEntity<ApiResponse<PopularWatchingRoomListResponse>> getPopularRooms() {
        PopularWatchingRoomListResponse response = roomService.getPopularRooms();

        return ApiResponse.success(
                WatchingRoomSuccessCode.POPULAR_WATCHING_ROOM_LIST_RETRIEVED, response
        );
    }

    // 시청방 생성
    @PostMapping("/watching-rooms")
    public ResponseEntity<ApiResponse<CreateWatchingRoomResponse>> createRoom(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestBody @Valid CreateWatchingRoomRequest request
            ) {
        CreateWatchingRoomResponse response = roomService.createRoom(principal.memberId(), request);

        return ApiResponse.success(
                WatchingRoomSuccessCode.WATCHING_ROOM_CREATED, response
        );
    }

    // 시청방 삭제
    @DeleteMapping("/watching-rooms/{roomId}")
    public ResponseEntity<ApiResponse<Void>> deleteRoom(
            @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable(name = "roomId") Long roomId
    ) {
        roomService.deleteRoom(principal.memberId(), roomId);

        return ApiResponse.success(WatchingRoomSuccessCode.WATCHING_ROOM_DELETED);
    }

    // 시청방 참여자 목록 조회
    @GetMapping("/watching-rooms/{roomId}/participants")
    public ResponseEntity<ApiResponse<WatchingRoomParticipantListResponse>> getRoomParticipants(
            @PathVariable(name = "roomId") Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        WatchingRoomParticipantListResponse response = roomService.getRoomParticipants(
                roomId, principal.memberId()
        );

        return ApiResponse.success(
                WatchingRoomSuccessCode.WATCHING_ROOM_PARTICIPANT_LIST_RETRIEVED, response
        );
    }

    // 시청방 상세 조회
    @GetMapping("/watching-rooms/{roomId}")
    public ResponseEntity<ApiResponse<WatchingRoomDetailResponse>> getRoomDetail(
            @PathVariable(name = "roomId") Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        WatchingRoomDetailResponse response = roomService.getRoomDetail(
                roomId, principal.memberId()
        );

        return ApiResponse.success(
                WatchingRoomSuccessCode.WATCHING_ROOM_RETRIEVED, response
        );
    }

    // 내가 만든 방 목록 조회
    @GetMapping("/members/me/watching-rooms")
    public ResponseEntity<ApiResponse<MyWatchingRoomListResponse>> getMyRooms(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam(required = false) @Size(max = 10) List<String> tags,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1000) Integer page,
            @RequestParam(defaultValue = "5") @Min(1) @Max(50) Integer size
    ) {
        MyWatchingRoomListResponse response = roomService.getMyRooms(
                principal.memberId(), tags, page, size
        );

        return ApiResponse.success(
                WatchingRoomSuccessCode.MY_WATCHING_ROOM_LIST_RETRIEVED, response
        );
    }

    // 시청 기록 목록 조회
    @GetMapping("/members/me/watching-histories")
    public ResponseEntity<ApiResponse<WatchingHistoryListResponse>> getMyHistories(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam(required = false) @Size(max = 10) List<String> tags,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1000) Integer page,
            @RequestParam(defaultValue = "5") @Min(1) @Max(50) Integer size
    ) {
        WatchingHistoryListResponse response = roomService.getMyHistories(
                principal.memberId(), tags, page, size
        );

        return ApiResponse.success(
                WatchingRoomSuccessCode.WATCHING_HISTORY_LIST_RETRIEVED, response
        );
    }

    // 시청방 목록 조회
    @GetMapping("/watching-rooms")
    public ResponseEntity<ApiResponse<WatchingRoomListResponse>> getRooms(
            @ModelAttribute @Valid WatchingRoomListRequest request
            ) {
        WatchingRoomListResponse response = roomService.getRooms(request);

        return ApiResponse.success(
                WatchingRoomSuccessCode.WATCHING_ROOM_LIST_RETRIEVED, response
        );
    }

}
