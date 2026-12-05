package com.aadi.sandesh.dto.connection;

import com.aadi.sandesh.domain.enums.RelationshipStatus;

import java.util.UUID;

public record ConnectionStateResponse(UUID userId, RelationshipStatus status) {
}
