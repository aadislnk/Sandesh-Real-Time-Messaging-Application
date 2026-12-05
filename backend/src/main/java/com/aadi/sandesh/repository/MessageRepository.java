package com.aadi.sandesh.repository;


import com.aadi.sandesh.domain.Message;
import com.aadi.sandesh.domain.enums.MessageType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {

    Optional<Message> findBySenderIdAndClientMessageId(UUID senderId, String clientMessageId);

    Optional<Message> findByIdAndConversationId(UUID id, UUID conversationId);

    Optional<Message> findTopByConversationIdOrderBySequenceNumberDesc(UUID conversationId);

    @Query("""
            select m from Message m 
                where m.conversationId = :conversationId
                    and m.sequenceNumber > :afterSequence
                        order by m.sequenceNumber asc
            """)
    Slice<Message> findMessagesAfterSequence(
            @Param("conversationId") UUID conversationId,
            @Param("afterSequence") long afterSequence,
            Pageable pageable
    );

    @Query("""
            select m from Message m 
                where m.conversationId = :conversationId
                        order by m.sequenceNumber desc
            """)
    Slice<Message> findLatestMessages(
            @Param("conversationId") UUID conversationId,
            Pageable pageable
    );

    @Query("""
                select m
                    from Message m
                        join ConversationMember cm on cm.conversationId=m.conversationId
                            where cm.userId = :userId
                                and lower(m.content) like lower(concat('%',:query,'%'))
                                            order by m.createdAt desc
            """)
    Slice<Message> searchVisibleMessages(UUID userId, String query, Pageable pageable);


    @Query("""
            select m.conversationId, max(m.sequenceNumber) from Message m
                    where m.conversationId in :conversationIds
                            group by m.conversationId
            """)
    List<Object[]> findLatestSequences(
            @Param("conversationIds") Collection<UUID> conversationIds
    );
    @Query("""
            select m.conversationId, m.content, m.createdAt
                    from Message m
                            join ConversationMember cm
                                    on cm.conversationId = m.conversationId
                                            and cm.userId = :userId
                   where m.conversationId in :conversationIds
                     and m.sequenceNumber = (
                       select max(m2.sequenceNumber)
                                   from Message m2
                                     where m2.conversationId = m.conversationId
                        )
            
            """)
    List<Object[]> findLatestMessagePreviews(
            @Param("userId") UUID userId,
            @Param("conversationIds") Collection<UUID> conversationIds
    );

    @Query("""
            select cm.conversationId, count(m.id)
            from ConversationMember cm join Message m on m.conversationId = cm.conversationId
            where cm.userId = :userId
              and cm.conversationId in :conversationIds
              and m.sequenceNumber > cm.lastReadSequence
              and m.senderId <> :userId
              and m.messageType = :messageType
            group by cm.conversationId
            """)
    List<Object[]> findUnreadCounts(
            @Param("userId") UUID userId,
            @Param("conversationIds") Collection<UUID> conversationIds,
            @Param("messageType") MessageType messageType
    );

    @Query("""
            select count(m.id)
            from ConversationMember cm join Message m on m.conversationId = cm.conversationId
            where cm.userId = :userId
              and cm.conversationId = :conversationId
              and m.sequenceNumber > cm.lastReadSequence
              and m.senderId <> :userId
              and m.messageType = :messageType
            """)
    long countUnreadMessages(
            @Param("userId") UUID userId,
            @Param("conversationId") UUID conversationId,
            @Param("messageType") MessageType messageType
    );
    @Query("""
            select m from Message m
                    join MessageReceipt r
                            on r.messageId = m.id
                                    where m.conversationId = :conversationId
                                            and r.userId = :userId
            """)
    List<Message> findMessageWithReceiptForUser(
            @Param("conversationId") UUID conversationId,
            @Param("userId") UUID userId
    );
}
