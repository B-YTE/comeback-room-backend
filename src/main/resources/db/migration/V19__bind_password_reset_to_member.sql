ALTER TABLE email_verifications
    ADD COLUMN password_reset_member_id BIGINT,
    ADD CONSTRAINT fk_email_verifications_password_reset_member
        FOREIGN KEY (password_reset_member_id) REFERENCES members (id) ON DELETE CASCADE;
