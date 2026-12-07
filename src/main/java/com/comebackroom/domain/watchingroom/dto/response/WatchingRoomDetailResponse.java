package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

@Builder(access = AccessLevel.PROTECTED)
public record WatchingRoomDetailResponse(
        LocalDateTime serverTime,
        Long roomId,
        String title,
        String videoUrl,
        String videoTitle,
        String videoThumbnailUrl,
        Integer videoDurationSeconds,
        Host host,
        Boolean isHost,
        Boolean isPublic,
        String privateCode,
        RoomStatus status,
        LocalDateTime startAt,
        LocalDateTime endAt,
        Boolean joinable,
        LocalDateTime enterableAt,
        Integer currentPositionSeconds,
        Integer currentParticipants,
        Integer totalParticipants,
        Integer maxParticipants,
        List<String> tags
) {

    public record Host(
            Long memberId,
            String nickname
    ) {
        public static Host from(Profile hostProfile) {
            return new Host(
                    hostProfile.getMember().getId(),
                    hostProfile.getNickname()
            );
        }
    }

    public static WatchingRoomDetailResponse of(
            LocalDateTime now, WatchingRoom room, Profile hostProfile, Long requesterId,
            Integer currentParticipants, Integer totalParticipants,
            List<String> tags
    ) {
        boolean isHost = room.isHost(requesterId);
        String privateCode = isHost ? room.getPrivateCode() : null;
        Integer currentPositionSeconds = room.isLiveAt(now)
                ? room.currentPositionSecondsAt(now) : null;
        LocalDateTime enterableAt = room.statusAt(now) == RoomStatus.ENDED
                ? null : room.enterableAt();

        return WatchingRoomDetailResponse.builder()
                .serverTime(now)
                .roomId(room.getId())
                .title(room.getTitle())
                .videoUrl(room.getVideoUrl())
                .videoTitle(room.getVideoTitle())
                .videoThumbnailUrl(room.getVideoThumbnailUrl())
                .videoDurationSeconds(room.getVideoDurationSeconds())
                .host(Host.from(hostProfile))
                .isHost(isHost)
                .isPublic(room.getIsPublic())
                .privateCode(privateCode)
                .status(room.statusAt(now))
                .startAt(room.getStartAt())
                .endAt(room.getEndedAt())
                .joinable(room.isJoinableAt(now))
                .enterableAt(enterableAt)
                .currentPositionSeconds(currentPositionSeconds)
                .currentParticipants(currentParticipants)
                .totalParticipants(totalParticipants)
                .maxParticipants(room.getMaxParticipants())
                .tags(tags)
                .build();
    }
}
