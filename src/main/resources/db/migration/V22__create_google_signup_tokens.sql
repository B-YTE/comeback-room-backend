CREATE TABLE google_signup_tokens (
    token_hash VARCHAR(64) PRIMARY KEY,
    google_subject VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_google_signup_tokens_expires_at ON google_signup_tokens (expires_at);
