ALTER TABLE poll_votes
    ADD CONSTRAINT uk_poll_votes_poll_id_member_id UNIQUE (poll_id, member_id);