package com.comebackroom.domain.watchingroom.controller;

import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.response.CreateWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.JoinWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.PopularWatchingRoomListResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomDetailResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomParticipantListResponse;
import com.comebackroom.domain.watchingroom.response.WatchingRoomSuccessCode;
import com.comebackroom.domain.watchingroom.service.WatchingRoomService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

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

}
