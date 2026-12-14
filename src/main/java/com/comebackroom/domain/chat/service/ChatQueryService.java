package com.comebackroom.domain.chat.service;

import com.comebackroom.domain.chat.dto.query.ChatRow;
import com.comebackroom.domain.chat.dto.response.ChatListResponse;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ChatQueryService {

    private static final long FIRST_PAGE_CURSOR = 0L;

    private final ChatRepository chatRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final RoomPresenceStore presenceStore;
    private final Clock clock;

    @Transactional(readOnly = true)
    public ChatListResponse getChats(Long roomId, Long memberId, Long cursor, int size) {
        WatchingRoom room = getWatchingRoom(roomId);
        validateReadable(room, memberId, LocalDateTime.now(clock));

        long after = (cursor == null) ? FIRST_PAGE_CURSOR : cursor;
        List<ChatRow> rows = chatRepository.findPageAfter(roomId, after, PageRequest.of(0, size + 1));

        return ChatListResponse.of(rows, size, room.getHost().getId());
    }

    private WatchingRoom getWatchingRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    // 진행 예정, 진행 중: 방장, 시청 기록이 있는 회원, 지금 입장해 있는 회원(접속 중 또는 참가 API 직후 예약 중)
    // 종료: 공개방은 누구나, 비공개방은 방장 또는 시청 기록이 있는 회원
    // 기록을 먼저 보고 입장 여부(Redis)는 기록이 없을 때만 확인한다
    private void validateReadable(WatchingRoom room, Long memberId, LocalDateTime now) {
        boolean ended = room.statusAt(now) == RoomStatus.ENDED;
        if (ended & room.getIsPublic()) {
            return;
        }
        if (room.isHost(memberId) || roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)) {
            return;
        }
        if (!ended && presenceStore.isConnectedOrReserved(room.getId(), memberId)) {
            return;
        }
        throw new BusinessException(ended
                ? WatchingRoomErrorCode.NOT_WATCHING_ROOM_PARTICIPANT
                : WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINED);
    }
}
