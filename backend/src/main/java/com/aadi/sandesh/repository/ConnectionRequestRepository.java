package com.aadi.sandesh.repository;

import com.aadi.sandesh.domain.ConnectionRequest;
import com.aadi.sandesh.domain.enums.ConnectionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConnectionRequestRepository extends JpaRepository<ConnectionRequest, UUID> {
    @Query("select c.userLow as userLow, c.userHigh as userHigh from ConnectionRequest c where c.id = :id")
    Optional<RequestPair> findPairById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ConnectionRequest c where c.userLow = :low and c.userHigh = :high")
    Optional<ConnectionRequest> findPairForUpdate(@Param("low") UUID low, @Param("high") UUID high);

    @Query("""
            select c from ConnectionRequest c
            where c.status = :status and (c.userLow = :userId or c.userHigh = :userId)
            order by c.createdAt desc
            """)
    List<ConnectionRequest> findAllForUser(
            @Param("userId") UUID userId,
            @Param("status") ConnectionStatus status);

    @Query("""
            select c from ConnectionRequest c
            where (c.userLow = :userId and c.userHigh in :otherUserIds)
               or (c.userHigh = :userId and c.userLow in :otherUserIds)
            """)
    List<ConnectionRequest> findAllBetween(
            @Param("userId") UUID userId,
            @Param("otherUserIds") List<UUID> otherUserIds);

    boolean existsByUserLowAndUserHighAndStatus(UUID userLow, UUID userHigh, ConnectionStatus status);

    interface RequestPair {
        UUID getUserLow();

        UUID getUserHigh();
    }
}
