ALTER TABLE users ADD COLUMN username VARCHAR(40);

UPDATE users
SET username = 'user_' || replace(id::text, '-', '')
WHERE username IS NULL;

ALTER TABLE users ALTER COLUMN username SET NOT NULL;
CREATE UNIQUE INDEX ux_users_username ON users (lower(username));

CREATE TABLE connection_requests
(
    id          UUID        PRIMARY KEY,
    user_low    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    user_high   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    requested_by UUID       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status      VARCHAR(20) NOT NULL,
    created_at  TIMESTAMP   NOT NULL,
    updated_at  TIMESTAMP   NOT NULL,

    CONSTRAINT ck_connection_pair_order CHECK (user_low < user_high),
    CONSTRAINT ck_connection_requester CHECK (requested_by = user_low OR requested_by = user_high),
    CONSTRAINT ck_connection_status CHECK (status IN ('PENDING', 'CONNECTED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT uq_connection_pair UNIQUE (user_low, user_high)
);

CREATE INDEX idx_connection_requests_low_status_created
    ON connection_requests (user_low, status, created_at DESC);
CREATE INDEX idx_connection_requests_high_status_created
    ON connection_requests (user_high, status, created_at DESC);
