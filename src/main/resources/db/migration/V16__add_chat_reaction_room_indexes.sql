CREATE INDEX idx_chats_room_id_id
    ON chats (room_id, id);

CREATE INDEX idx_reactions_room_id_video_position_seconds
    ON reactions (room_id, video_position_seconds);