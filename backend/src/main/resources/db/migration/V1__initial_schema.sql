-- users
CREATE TABLE users
(
    id            UUID         PRIMARY KEY,
    display_name  VARCHAR(80)  NOT NULL,
    email         VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    enabled       BOOLEAN      NOT NULL,
    created_at    TIMESTAMP    NOT NULL,
    updated_at    TIMESTAMP    NOT NULL
);

-- conversations
CREATE TABLE conversations
(
    id                    UUID        PRIMARY KEY,
    type                  VARCHAR(20) NOT NULL,
    title                 VARCHAR(120),
    created_by            UUID        NOT NULL REFERENCES users (id),
    next_message_sequence BIGINT      NOT NULL DEFAULT 1,
    created_at            TIMESTAMP   NOT NULL,
    updated_at            TIMESTAMP   NOT NULL
);

-- conversation_members
CREATE TABLE conversation_members
(
    id                     UUID        PRIMARY KEY,
    conversation_id        UUID        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    user_id                UUID        NOT NULL REFERENCES users (id),
    role                   VARCHAR(20) NOT NULL,
    last_read_sequence     BIGINT      NOT NULL DEFAULT 0,
    joined_at              TIMESTAMP   NOT NULL,
    muted_until            TIMESTAMP,
    hidden_after_sequence  BIGINT,

    UNIQUE (conversation_id, user_id)
);

CREATE INDEX idx_member_user ON conversation_members (user_id);

-- messages
CREATE TABLE messages
(
    id                UUID         PRIMARY KEY,
    conversation_id   UUID         NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    sender_id         UUID         NOT NULL REFERENCES users (id),
    client_message_id VARCHAR(100) NOT NULL,
    sequence_number   BIGINT       NOT NULL,
    message_type      VARCHAR(20)  NOT NULL,
    content           VARCHAR(4000) NOT NULL,
    created_at        TIMESTAMP    NOT NULL,

    UNIQUE (sender_id, client_message_id),
    UNIQUE (conversation_id, sequence_number)
);

CREATE INDEX idx_message_conversation_sequence ON messages (conversation_id, sequence_number DESC);

-- message_receipts
CREATE TABLE message_receipts
(
    id           UUID PRIMARY KEY,
    message_id   UUID      NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    user_id      UUID      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    delivered_at TIMESTAMP,
    read_at      TIMESTAMP,

    UNIQUE (message_id, user_id)
);

CREATE INDEX idx_receipts_user ON message_receipts (user_id, delivered_at, read_at);

-- outbox_events
CREATE TABLE outbox_events
(
    id             UUID        PRIMARY KEY,
    aggregate_type VARCHAR(40) NOT NULL,
    aggregate_id   UUID        NOT NULL,
    event_type     VARCHAR(60) NOT NULL,
    payload_json   TEXT        NOT NULL,
    status         VARCHAR(20) NOT NULL,
    attempts       INTEGER     NOT NULL DEFAULT 0,
    available_at   TIMESTAMP   NOT NULL,
    created_at     TIMESTAMP   NOT NULL,
    published_at   TIMESTAMP,
    last_error     TEXT
);

CREATE INDEX idx_outbox_ready ON outbox_events (status, available_at, created_at);

-- processed_events
CREATE TABLE processed_events
(
    event_id     UUID      PRIMARY KEY,
    processed_at TIMESTAMP NOT NULL
);

