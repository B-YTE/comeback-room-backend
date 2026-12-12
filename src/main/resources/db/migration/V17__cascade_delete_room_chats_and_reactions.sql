-- 시청방을 삭제하면 그 방의 채팅과 리액션도 DB와 함께 삭제한다
ALTER TABLE chats
    DROP CONSTRAINT fk_chats_room,
    ADD CONSTRAINT fk_chats_room
         FOREIGN KEY (room_id) REFERENCES watching_rooms (id) ON DELETE CASCADE;

ALTER TABLE reactions
    DROP CONSTRAINT fk_reactions_room,
    ADD CONSTRAINT fk_reactions_room
         FOREIGN KEY (room_id) REFERENCES watching_rooms (id) ON DELETE CASCADE;