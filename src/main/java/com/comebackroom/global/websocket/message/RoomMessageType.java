package com.comebackroom.global.websocket.message;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum RoomMessageType {

    CHAT_MESSAGE("chats"),
    REACTION_BURST("reactions"),

    ROOM_STARTED("events"),
    ROOM_ENDED("events"),
    ROOM_DELETED("events"),
    PARTICIPANT_COUNT_CHANGED("events");

    private static final String ROOM_DESTINATION_FORMAT = "/sub/watching-rooms/%d/%s";

    private final String channel;

    public String destination(Long roomId) {
        return ROOM_DESTINATION_FORMAT.formatted(roomId, channel);
    }
}
