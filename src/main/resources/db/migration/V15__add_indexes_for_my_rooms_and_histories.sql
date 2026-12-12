CREATE INDEX idx_watching_rooms_host_member_id_start_at_id
    ON watching_rooms (host_member_id, start_at DESC, id DESC);

CREATE INDEX idx_room_participants_member_id
    ON room_participants (member_id);
