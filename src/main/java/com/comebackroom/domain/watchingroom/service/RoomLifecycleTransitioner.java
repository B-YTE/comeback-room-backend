package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.watchingroom.event.RoomEndedEvent;
import com.comebackroom.domain.watchingroom.event.RoomStartedEvent;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RoomLifecycleTransitioner {

    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final ApplicationEventPublisher eventPublisher;


    // 시작 - 방 상태 LIVE 전환 -> 시작 순간 방에 있던 회원의 시청 기록 insert -> 시작 이벤트 발행
    // 반환: true = 이번에 시작 처리 / false = 그사이 삭제되었거나 이미 처리됨 (아무것도 하지 않음)
    // 기록 저장이 실패하면 LIVE 전환도 롤백되어 다음 틱에 다시 시도된다
    @Transactional
    public boolean start(Long roomId, Set<Long> memberIds, LocalDateTime now) {
        if (watchingRoomRepository.markLive(roomId, now) == 0) {
            return false;
        }

        if (!memberIds.isEmpty()) {
            roomParticipantRepository.insertIgnoringExisting(roomId, memberIds, now);
        }

        eventPublisher.publishEvent(new RoomStartedEvent(roomId));
        return true;
    }

    @Transactional
    public boolean end(Long roomId, LocalDateTime now) {
        if (watchingRoomRepository.markEnded(roomId, now) == 0) {
            return false;
        }

        eventPublisher.publishEvent(new RoomEndedEvent(roomId));
        return true;
    }
}
