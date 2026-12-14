ALTER TABLE members
    ADD COLUMN withdrawn_at TIMESTAMPTZ,
    DROP CONSTRAINT ck_members_provider_required_fields;

ALTER TABLE members
    ADD CONSTRAINT ck_members_provider_required_fields CHECK (
        (withdrawn_at IS NULL AND (
            (provider = 'LOCAL'
                AND login_id IS NOT NULL AND BTRIM(login_id) <> ''
                AND password IS NOT NULL AND BTRIM(password) <> ''
                AND email IS NOT NULL AND BTRIM(email) <> ''
                AND provider_id IS NULL)
            OR
            (provider = 'GOOGLE'
                AND login_id IS NULL AND password IS NULL
                AND email IS NOT NULL AND BTRIM(email) <> ''
                AND provider_id IS NOT NULL AND BTRIM(provider_id) <> '')
        ))
        OR
        (withdrawn_at IS NOT NULL AND provider IN ('LOCAL', 'GOOGLE')
            AND login_id IS NULL AND password IS NULL
            AND email IS NULL AND provider_id IS NULL)
    );

ALTER TABLE profiles
    ADD COLUMN pending_image_deletion_key VARCHAR(500),
    DROP CONSTRAINT uk_profiles_nickname;

-- 탈퇴한 회원의 표시 이름만 여러 프로필에서 공유한다.
CREATE UNIQUE INDEX uk_profiles_nickname ON profiles (nickname)
    WHERE nickname <> '탈퇴한 회원';
