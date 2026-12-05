package com.aadi.sandesh.domain;

import com.aadi.sandesh.domain.enums.ConnectionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "connection_requests", uniqueConstraints = @UniqueConstraint(
        name = "uq_connection_pair", columnNames = {"user_low", "user_high"}), indexes = {
        @Index(name = "idx_connection_requests_low_status_created", columnList = "user_low,status,created_at"),
        @Index(name = "idx_connection_requests_high_status_created", columnList = "user_high,status,created_at")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConnectionRequest {
    @Id
    private UUID id;

    @Column(name = "user_low", nullable = false)
    private UUID userLow;

    @Column(name = "user_high", nullable = false)
    private UUID userHigh;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConnectionStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ConnectionRequest(UUID userLow, UUID userHigh, UUID requestedBy) {
        this.id = UUID.randomUUID();
        this.userLow = userLow;
        this.userHigh = userHigh;
        this.requestedBy = requestedBy;
        this.status = ConnectionStatus.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void connect() {
        status = ConnectionStatus.CONNECTED;
        updatedAt = Instant.now();
    }

    public void reject() {
        status = ConnectionStatus.REJECTED;
        updatedAt = Instant.now();
    }

    public void cancel() {
        status = ConnectionStatus.CANCELLED;
        updatedAt = Instant.now();
    }

    public void requestAgain(UUID requesterId) {
        requestedBy = requesterId;
        status = ConnectionStatus.PENDING;
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    public UUID otherUser(UUID userId) {
        return userLow.equals(userId) ? userHigh : userLow;
    }
}
