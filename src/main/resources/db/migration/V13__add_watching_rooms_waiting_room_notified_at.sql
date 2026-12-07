ALTER TABLE watching_rooms
        ADD COLUMN waiting_room_notified_at TIMESTAMP;

-- 아직 알림을 안 보낸 방만 담는 인덱스
CREATE INDEX idx_watching_rooms_waiting_room_unnotified
    ON watching_rooms (start_at)
    WHERE waiting_room_notified_at iS NULL;