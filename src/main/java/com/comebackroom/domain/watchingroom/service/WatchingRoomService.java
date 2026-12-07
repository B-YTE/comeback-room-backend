package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.dto.query.RoomWithParticipantCount;
import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.response.CreateWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.JoinWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.PopularWatchingRoomListResponse;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.youtube.VideoInfo;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoResolver;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.websocket.ticket.WebSocketTicketStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;

import com.comebackroom.domain.watchingroom.dto.response.PopularWatchingRoomListResponse.PopularWatchingRoomResponse;

@Slf4j
@Service
@RequiredArgsConstructor
public class WatchingRoomService {

    private static final int POPULAR_ROOM_LIMIT = 10;
    private static final long POPULAR_PERIOD_DAYS = 7;

    private final Clock clock;

    private final RoomPresenceStore presenceStore;
    private final WebSocketTicketStore ticketStore;

    private final WatchingRoomCreator roomCreator;
    private final YoutubeVideoResolver videoResolver;

    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final MemberRepository memberRepository;
    private final ProfileRepository profileRepository;


    // 시청방 참가
    // Redis 대기 동안 DB 커넥션을 붙잡지 않기 위해 @Transactional 생략
    public JoinWatchingRoomResponse joinRoom(
            Long roomId, Long requesterId, JoinWatchingRoomRequest request
    ) {
        LocalDateTime now = LocalDateTime.now(clock);
        WatchingRoom room = getRoom(roomId);

        if (!room.isJoinable(now)) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINABLE);
        }

        if (requiresPrivateCode(room, requesterId)) {
            validatePrivateCode(room, request.privateCode());
        }

        boolean isReserved = presenceStore.reserve(
                roomId, requesterId, room.getMaxParticipants(), WebSocketTicketStore.TTL
        );
        if (!isReserved) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_FULL);
        }

        String tabId = UUID.randomUUID().toString();
        String ticket = ticketStore.issue(requesterId, roomId, tabId);

        boolean live = room.isLiveAt(now);
        if (live) {
            recordParticipation(room, requesterId);
        }

        log.info("시청방 참가 성공 roomId={} memberId={} tabId={} live={}", roomId, requesterId, tabId, live);
        return JoinWatchingRoomResponse.of(
                roomId, live ? RoomStatus.LIVE : RoomStatus.SCHEDULED,
                now, ticket, tabId, WebSocketTicketStore.TTL
        );
    }

    // 시청방 나가기
    public void leaveRoom(Long roomId, Long requesterId, String tabId) {
        if (!watchingRoomRepository.existsById(roomId)) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND);
        }

        try {
            boolean fullyLeft = presenceStore.disconnect(roomId, requesterId, tabId);
            log.info("시청방 나가기 성공 roomId={} memberId={} tabId={} fullyLeft={}",
                    roomId, requesterId, tabId, fullyLeft);
        } catch (RuntimeException e) {
            log.error("시청방 나가기 처리 실패 roomId={} memberId={} tabId={}", roomId, requesterId, tabId, e);
        }
    }

    // 인기 시청방 목록 조회
    @Transactional(readOnly = true)
    public PopularWatchingRoomListResponse getPopularRooms() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime since = now.minusDays(POPULAR_PERIOD_DAYS);

        List<RoomWithParticipantCount> popularRooms = roomParticipantRepository
                .findPopularRooms(now, since, PageRequest.of(0, POPULAR_ROOM_LIMIT));
        if (popularRooms.isEmpty()) {
            return PopularWatchingRoomListResponse.of(List.of());
        }

        List<Long> hostIds = popularRooms.stream()
                .map(popularRoom -> popularRoom.room().getHost().getId())
                .distinct().toList();
        Map<Long, Profile> profileByMemberId = toProfileByMemberId(profileRepository.findByMemberIdIn(hostIds));

        return PopularWatchingRoomListResponse.of(
                toPopularRoomResponses(popularRooms, profileByMemberId)
        );
    }

    // 시청방 생성
    public CreateWatchingRoomResponse createRoom(
            Long requesterId, CreateWatchingRoomRequest request
    ) {
        LocalDateTime now = LocalDateTime.now(clock);

        validateStartAt(request.startAt(), now);

        Profile profile = profileRepository.findByMemberId(requesterId)
                .orElseThrow(() -> new BusinessException(GlobalErrorCode.UNAUTHORIZED));

        VideoInfo video = videoResolver.resolve(request.videoUrl());

        CreatedWatchingRoom createdRoom = createOrThrowConflict(
                requesterId, request, video, now
        );

        log.info("시청방 생성 성공 roomId={} memberId={}", createdRoom.room().getId(), requesterId);
        return CreateWatchingRoomResponse.of(createdRoom, profile.getNickname());
    }


    // === Helper method ===
    private WatchingRoom getRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    private boolean requiresPrivateCode(WatchingRoom room, Long memberId) {
        return !room.getIsPublic()
                && !room.isHost(memberId)
                && !presenceStore.isConnected(room.getId(), memberId)
                && !roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId);
    }

    private void validatePrivateCode(WatchingRoom room, String privateCode) {
        if (privateCode == null) {
            throw new BusinessException(WatchingRoomErrorCode.PRIVATE_CODE_REQUIRED);
        }
        if (!room.getPrivateCode().equals(privateCode)) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_PRIVATE_CODE);
        }
    }

    private void recordParticipation(WatchingRoom room, Long memberId) {
        if (roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)) {
            return;
        }
        try {
            roomParticipantRepository.save(RoomParticipant.builder()
                    .room(room)
                    .member(memberRepository.getReferenceById(memberId))
                    .build());
        } catch (DataIntegrityViolationException e) {
            if (!roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)) {
                throw e;
            }
            log.debug("시청 기록이 동시에 저장되어 넘김 roomId={} memberId={}", room.getId(), memberId);
        }
    }

    private Map<Long, Profile> toProfileByMemberId(List<Profile> profiles) {
        Map<Long, Profile> profileByMemberId = new HashMap<>();
        for (Profile profile : profiles) {
            profileByMemberId.put(profile.getMember().getId(), profile);
        }
        return profileByMemberId;
    }

    private List<PopularWatchingRoomResponse> toPopularRoomResponses(
            List<RoomWithParticipantCount> popularRooms, Map<Long, Profile> profileByMemberId
    ) {
        List<PopularWatchingRoomResponse> responses = new ArrayList<>();
        for (RoomWithParticipantCount popularRoom : popularRooms) {
            WatchingRoom room = popularRoom.room();
            Long hostId = room.getHost().getId();
            Profile hostProfile = profileByMemberId.get(hostId);
            responses.add(PopularWatchingRoomResponse.of(
                    room, hostProfile, Math.toIntExact(popularRoom.totalParticipants())
            ));
        }
        return responses;
    }

    private void validateStartAt(LocalDateTime startAt, LocalDateTime now) {
        if (startAt.isBefore(now.plusMinutes(5)) || startAt.isAfter(now.plusDays(30))) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_START_TIME);
        }
    }

    private CreatedWatchingRoom createOrThrowConflict(
            Long hostId, CreateWatchingRoomRequest request, VideoInfo video, LocalDateTime now
    ) {
        try {
            return roomCreator.createWithTags(hostId, request, video, now);
        } catch (PessimisticLockingFailureException e) {
            log.warn("시청방 생성 락 대기 실패 memberId={}", hostId);
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_CREATE_CONFLICT);
        }
    }

}
