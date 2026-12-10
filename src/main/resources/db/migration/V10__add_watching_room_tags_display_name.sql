ALTER TABLE watching_room_tags
    ADD COLUMN display_name VARCHAR(20) NOT NULL;

ALTER TABLE watching_room_tags
    ADD CONSTRAINT uk_watching_room_tags_room_tag UNIQUE (room_id, tag_id);