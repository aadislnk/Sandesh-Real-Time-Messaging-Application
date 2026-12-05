package com.aadi.sandesh.dto.connection;

import java.time.Instant;
import java.util.UUID;

public record ConnectionRequestResponse(
        UUID id,
        UUID userId,
        String username,
        String displayName,
        Instant createdAt
) {
}
