package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.youtube.VideoInfo;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WatchingRoomCreator {

    private static final int MAX_ACTIVE_ROOMS_PER_HOST = 10;

    private final MemberRepository memberRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final WatchingRoomTagService watchingRoomTagService;


    @Transactional
    public CreatedWatchingRoom createWithTags(Long hostId,
                                              CreateWatchingRoomRequest request,
                                              VideoInfo video,
                                              LocalDateTime now) {

        // 같은 방장의 동시 요청 예방
        Member host = memberRepository.findWithLockByIdAndWithdrawnAtIsNull(hostId)
                .orElseThrow(() -> new BusinessException(GlobalErrorCode.UNAUTHORIZED));

        WatchingRoom room = WatchingRoom.builder()
                .host(host)
                .title(request.title())
                .videoUrl(request.videoUrl())
                .videoTitle(video.title())
                .videoThumbnailUrl(video.thumbnailUrl())
                .videoDurationSeconds(video.durationSeconds())
                .maxParticipants(request.maxParticipants())
                .isPublic(request.isPublic())
                .privateCode(request.privateCode())
                .startAt(request.startAt())
                .build();

        // 종료되지 않은 내가 만든 방 개수 확인
        if (watchingRoomRepository.countNotEndedByHost(hostId, now)
                >= MAX_ACTIVE_ROOMS_PER_HOST) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_LIMIT_EXCEEDED);
        }

        // 같은 시간대의 내가 만든 방 존재 여부 확인
        if (watchingRoomRepository.existsOverlappingByHost(hostId, room.getStartAt(), room.getEndedAt())) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_TIME_OVERLAP);
        }

        // 시청방 저장
        watchingRoomRepository.save(room);

        // 시청방 - 태그 연결
        List<String> tagNames = request.tags() == null
                ? List.of()
                : watchingRoomTagService.attach(room, request.tags());

        return new CreatedWatchingRoom(room, tagNames);
    }
}
