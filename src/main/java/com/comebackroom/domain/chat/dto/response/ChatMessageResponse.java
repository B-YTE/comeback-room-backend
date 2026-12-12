package com.comebackroom.domain.chat.dto.response;

import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.member.entity.Profile;

import java.time.LocalDateTime;

public record ChatMessageResponse(
        Long chatId,
        Sender sender,
        String content,
        Integer videoPositionSecond,
        LocalDateTime createdAt
) {
    public record Sender(
            Long memberId,
            String nickname,
            String profileImageUrl,
            Boolean isHost
    ) {
    }

    public static ChatMessageResponse of(Chat chat, Long senderId, Profile senderProfile, boolean isHost) {
        Sender sender = new Sender(
                senderId,
                senderProfile.getNickname(),
                senderProfile.getProfileImageUrl(),
                isHost
        );
        return new ChatMessageResponse(
                chat.getId(),
                sender,
                chat.getContent(),
                chat.getVideoPositionSeconds(),
                chat.getCreatedAt()
        );
    }
}
