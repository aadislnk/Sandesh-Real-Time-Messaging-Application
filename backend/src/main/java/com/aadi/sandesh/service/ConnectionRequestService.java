package com.aadi.sandesh.service;

import com.aadi.sandesh.domain.ConnectionRequest;
import com.aadi.sandesh.domain.UserAccount;
import com.aadi.sandesh.domain.enums.ConnectionStatus;
import com.aadi.sandesh.domain.enums.RelationshipStatus;
import com.aadi.sandesh.dto.connection.ConnectionRequestResponse;
import com.aadi.sandesh.dto.connection.ConnectionStateResponse;
import com.aadi.sandesh.exception.ConflictException;
import com.aadi.sandesh.exception.ForbiddenException;
import com.aadi.sandesh.exception.NotFoundException;
import com.aadi.sandesh.repository.ConnectionRequestRepository;
import com.aadi.sandesh.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ConnectionRequestService {
    private final ConnectionRequestRepository connectionRepository;
    private final UserAccountRepository userRepository;

    @Transactional
    public ConnectionStateResponse send(UUID requesterId, UUID recipientId) {
        if (requesterId.equals(recipientId)) {
            throw new ConflictException("You cannot send a connection request to yourself.");
        }

        lockUsers(requesterId, recipientId);
        var pair = pair(requesterId, recipientId);
        var existing = connectionRepository.findPairForUpdate(pair.low(), pair.high());

        if (existing.isEmpty()) {
            connectionRepository.save(new ConnectionRequest(pair.low(), pair.high(), requesterId));
            return new ConnectionStateResponse(recipientId, RelationshipStatus.OUTGOING_PENDING);
        }

        var request = existing.get();
        switch (request.getStatus()) {
            case CONNECTED -> throw new ConflictException("You are already connected.");
            case PENDING -> {
                if (request.getRequestedBy().equals(requesterId)) {
                    throw new ConflictException("A connection request is already pending.");
                }
                request.connect();
                return new ConnectionStateResponse(recipientId, RelationshipStatus.CONNECTED);
            }
            case REJECTED, CANCELLED -> {
                request.requestAgain(requesterId);
                return new ConnectionStateResponse(recipientId, RelationshipStatus.OUTGOING_PENDING);
            }
        }
        throw new IllegalStateException("Unsupported connection status");
    }

    @Transactional(readOnly = true)
    public List<ConnectionRequestResponse> incoming(UUID userId) {
        return requestsFor(userId, true);
    }

    @Transactional(readOnly = true)
    public List<ConnectionRequestResponse> outgoing(UUID userId) {
        return requestsFor(userId, false);
    }

    @Transactional
    public ConnectionStateResponse accept(UUID userId, UUID requestId) {
        var request = lockRequest(userId, requestId);
        requirePending(request);
        if (request.getRequestedBy().equals(userId)) {
            throw new ForbiddenException("Only the recipient can accept this request.");
        }
        request.connect();
        return new ConnectionStateResponse(request.otherUser(userId), RelationshipStatus.CONNECTED);
    }

    @Transactional
    public ConnectionStateResponse reject(UUID userId, UUID requestId) {
        var request = lockRequest(userId, requestId);
        requirePending(request);
        if (request.getRequestedBy().equals(userId)) {
            throw new ForbiddenException("Only the recipient can reject this request.");
        }
        request.reject();
        return new ConnectionStateResponse(request.otherUser(userId), RelationshipStatus.NONE);
    }

    @Transactional
    public void cancel(UUID userId, UUID requestId) {
        var request = lockRequest(userId, requestId);
        requirePending(request);
        if (!request.getRequestedBy().equals(userId)) {
            throw new ForbiddenException("Only the requester can cancel this request.");
        }
        request.cancel();
    }

    @Transactional(readOnly = true)
    public boolean connected(UUID firstUserId, UUID secondUserId) {
        var pair = pair(firstUserId, secondUserId);
        return connectionRepository.existsByUserLowAndUserHighAndStatus(
                pair.low(), pair.high(), ConnectionStatus.CONNECTED);
    }

    private List<ConnectionRequestResponse> requestsFor(UUID userId, boolean incoming) {
        var requests = connectionRepository.findAllForUser(userId, ConnectionStatus.PENDING).stream()
                .filter(request -> incoming
                        ? !request.getRequestedBy().equals(userId)
                        : request.getRequestedBy().equals(userId))
                .toList();
        if (requests.isEmpty()) {
            return List.of();
        }
        var peers = userRepository.findAllById(
                        requests.stream().map(request -> request.otherUser(userId)).toList())
                .stream().collect(Collectors.toMap(UserAccount::getId, user -> user));
        return requests.stream().map(request -> {
            var peer = peers.get(request.otherUser(userId));
            return new ConnectionRequestResponse(
                    request.getId(), peer.getId(), peer.getUsername(), peer.getDisplayName(), request.getCreatedAt());
        }).toList();
    }

    private ConnectionRequest lockRequest(UUID userId, UUID requestId) {
        var initial = connectionRepository.findPairById(requestId)
                .orElseThrow(() -> new NotFoundException("Connection request not found."));
        lockUsers(initial.getUserLow(), initial.getUserHigh());
        var request = connectionRepository.findPairForUpdate(initial.getUserLow(), initial.getUserHigh())
                .orElseThrow(() -> new NotFoundException("Connection request not found."));
        if (!request.getId().equals(requestId)) {
            throw new NotFoundException("Connection request not found.");
        }
        if (!request.getUserLow().equals(userId) && !request.getUserHigh().equals(userId)) {
            throw new ForbiddenException("You cannot access this connection request.");
        }
        return request;
    }

    private void lockUsers(UUID firstUserId, UUID secondUserId) {
        List.of(firstUserId, secondUserId).stream()
                .sorted(Comparator.comparing(UUID::toString))
                .forEach(id -> userRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> new NotFoundException("User not found.")));
    }

    private void requirePending(ConnectionRequest request) {
        if (request.getStatus() != ConnectionStatus.PENDING) {
            throw new ConflictException("This connection request has already been processed.");
        }
    }

    private Pair pair(UUID first, UUID second) {
        return first.toString().compareTo(second.toString()) < 0
                ? new Pair(first, second) : new Pair(second, first);
    }

    private record Pair(UUID low, UUID high) {
    }
}
