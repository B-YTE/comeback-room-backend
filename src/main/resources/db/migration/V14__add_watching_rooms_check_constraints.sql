ALTER TABLE watching_rooms ALTER COLUMN ended_at SET NOT NULL;

ALTER TABLE watching_rooms
    ADD CONSTRAINT ck_watching_rooms_max_participants
        CHECK (max_participants >= 1),
    ADD CONSTRAINT ck_watching_rooms_video_duration
        CHECK (video_duration_seconds > 0),
    ADD CONSTRAINT ck_watching_rooms_time_range
        CHECK (ended_at > start_at),
    ADD CONSTRAINT ck_watching_rooms_private_code
        CHECK ((is_public AND private_code IS NULL)
            OR (NOT is_public AND private_code IS NOT NULL));