package com.aadi.sandesh.dto.user;


import com.aadi.sandesh.domain.enums.RelationshipStatus;

import java.util.UUID;

public record UserResponse(
        UUID id,
        String username,
        String displayName,
        RelationshipStatus relationshipStatus
) {
}
