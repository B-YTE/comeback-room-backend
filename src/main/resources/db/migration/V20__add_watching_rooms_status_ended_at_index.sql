CREATE INDEX idx_watching_rooms_status_ended_at
    ON watching_rooms (status, ended_at);