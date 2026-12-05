package com.aadi.sandesh.service;

import com.aadi.sandesh.dto.user.UserResponse;
import com.aadi.sandesh.domain.enums.RelationshipStatus;
import com.aadi.sandesh.repository.ConnectionRequestRepository;
import com.aadi.sandesh.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserDirectoryService {
    private final UserAccountRepository repository;
    private final ConnectionRequestRepository connectionRequestRepository;

    @Transactional(readOnly = true)
    public List<UserResponse> searchUsers(
            UUID currentUserId,
            String query
    ) {
        var normalized = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);

        var users = repository.searchUsers(
                currentUserId,
                normalized,
                PageRequest.of(0, 50)
        );

        if (users.isEmpty()) {
            return List.of();
        }

        var relationships = connectionRequestRepository.findAllBetween(
                        currentUserId,
                        users.stream().map(user -> user.getId()).toList())
                .stream()
                .collect(java.util.stream.Collectors.toMap(
                        request -> request.otherUser(currentUserId), request -> request));

        return users.stream().map(user -> {
            var relationship = relationships.get(user.getId());
            var status = relationship == null ? RelationshipStatus.NONE : switch (relationship.getStatus()) {
                case CONNECTED -> RelationshipStatus.CONNECTED;
                case PENDING -> relationship.getRequestedBy().equals(currentUserId)
                        ? RelationshipStatus.OUTGOING_PENDING : RelationshipStatus.INCOMING_PENDING;
                case REJECTED, CANCELLED -> RelationshipStatus.NONE;
            };
            return new UserResponse(user.getId(), user.getUsername(), user.getDisplayName(), status);
        }).toList();
    }
}
