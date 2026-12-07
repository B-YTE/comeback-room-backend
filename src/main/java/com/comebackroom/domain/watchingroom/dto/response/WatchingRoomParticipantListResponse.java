package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.member.entity.Profile;
import lombok.AccessLevel;
import lombok.Builder;

import java.util.List;

public record WatchingRoomParticipantListResponse(
        List<WatchingRoomParticipantResponse> participants
) {
    @Builder(access = AccessLevel.PROTECTED)
    public record WatchingRoomParticipantResponse(
            Long memberId,
            String nickname,
            String profileImageUrl,
            Boolean isHost
    ){
        public static WatchingRoomParticipantResponse of(Profile profile, Long hostId) {
            Long memberId = profile.getMember().getId();
            return WatchingRoomParticipantResponse.builder()
                    .memberId(memberId)
                    .nickname(profile.getNickname())
                    .profileImageUrl(profile.getProfileImageUrl())
                    .isHost(hostId.equals(memberId))
                    .build();
        }
    }

    public static WatchingRoomParticipantListResponse of(List<WatchingRoomParticipantResponse> responses) {
        return new WatchingRoomParticipantListResponse(responses);
    }
}
