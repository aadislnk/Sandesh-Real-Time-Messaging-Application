package com.aadi.sandesh.service;

import com.aadi.sandesh.domain.*;
import com.aadi.sandesh.domain.enums.ConversationType;
import com.aadi.sandesh.domain.enums.EventType;
import com.aadi.sandesh.domain.enums.MemberRole;
import com.aadi.sandesh.domain.enums.MessageType;
import com.aadi.sandesh.dto.conversation.*;
import com.aadi.sandesh.exception.ConflictException;
import com.aadi.sandesh.exception.NotFoundException;
import com.aadi.sandesh.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final UserAccountRepository userAccountRepository;
    private final ConnectionRequestService connectionRequestService;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository convMemberRepository;
    private final MessageRepository messageRepository;

    private final MembershipService membershipService;
    private final MessageService messageService;

    private final ConversationEventService conversationEventService;
    private final ReceiptService receiptService;

    @Transactional
    public ConversationResponse create(UUID creatorId, CreateConversationRequest request) {
        var memberIds = new LinkedHashSet<>(request.memberIds());
        memberIds.add(creatorId);

        if (request.type() == ConversationType.DIRECT && memberIds.size() != 2) {
            throw new ConflictException(
                    "A direct conversation must contain exactly two members"
            );
        }

        if (request.type() == ConversationType.GROUP && memberIds.size() < 3) {
            throw new ConflictException(
                    "A group conversation must contain at least three members"
            );
        }

        if (request.type() == ConversationType.DIRECT) {
            var existingConversationOptional = findDuplicateDirectConversation(memberIds);
            if (existingConversationOptional.isPresent()) {
                return toResponse(existingConversationOptional.get(), creatorId);
            }
        }

        var users = userAccountRepository.findAllById(memberIds);

        if (users.size() != memberIds.size()) {
            throw new NotFoundException("One or more conversation members do not exist");
        }

        if (request.type() == ConversationType.DIRECT) {
            var otherMemberId = memberIds.stream()
                    .filter(memberId -> !memberId.equals(creatorId))
                    .findFirst()
                    .orElseThrow();
            if (!connectionRequestService.connected(creatorId, otherMemberId)) {
                throw new ConflictException("You must be connected before starting a direct conversation.");
            }
        }

        var conversation = conversationRepository.save(
                new Conversation(
                        request.type(),
                        request.type() == ConversationType.GROUP ? request.title() : null,
                        creatorId
                )
        );

        var members = memberIds.stream()
                .map(memberId -> new ConversationMember(
                        conversation.getId(),
                        memberId,
                        memberId.equals(creatorId)
                                ? MemberRole.OWNER
                                : MemberRole.MEMBER
                )).toList();

        var recipientIds = members.stream().map(ConversationMember::getUserId).toList();

        convMemberRepository.saveAll(members);

        if (request.type() == ConversationType.GROUP) {
            var creatorName = users.stream()
                    .filter(user -> user.getId().equals(creatorId))
                    .findFirst()
                    .orElseThrow(() -> new NotFoundException("Creator not found"))
                    .getDisplayName();

            messageService.sendSystemMessage(
                    creatorId,
                    conversation.getId(),
                    creatorName + " started the conversation",
                    recipientIds
            );
        }

        var response = toResponse(conversation, creatorId);

        conversationEventService.conversationChangedForMembers(
                recipientIds,
                conversation.getId(),
                creatorId,
                EventType.CONVERSATION_CREATED,
                response
        );

        return response;
    }

    @Transactional(readOnly = true)
    public ConversationResponse get(
            UUID userId,
            UUID conversationId
    ) {
        membershipService.requireMember(conversationId, userId);

        var conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));

        return toResponse(conversation, userId);
    }

    @Transactional(readOnly = true)
    public List<ConversationResponse> list(UUID userId) {
        var conversations = conversationRepository.findAllForUser(userId);

        if (conversations.isEmpty()) {
            return List.of();
        }

        var conversationsIds = conversations.stream()
                .map(Conversation::getId).toList();

        var latestMessages =
                messageRepository.findLatestMessagePreviews(
                                userId,
                                conversationsIds
                        ).stream()
                        .collect(Collectors.toMap(row -> (UUID) row[0], row -> row));

        var unreadCounts = messageRepository.findUnreadCounts(
                        userId, conversationsIds, MessageType.TEXT)
                .stream()
                .collect(Collectors.toMap(row -> (UUID) row[0], row -> ((Number) row[1]).longValue()));

        var members = convMemberRepository.findConversationMemberResponses(conversationsIds);

        var membersByConversation = members.stream()
                .collect(
                        Collectors.groupingBy(
                                ConversationMemberResponse::conversationId
                        )
                );

        return conversations.stream()
                .map(conversation -> {
                    var conversationMembers = membersByConversation.getOrDefault(
                            conversation.getId(),
                            List.of()
                    );

                    var memberResponses =
                            conversationMembers.stream()
                                    .map(member -> new MemberResponse(
                                            member.userId(),
                                            member.displayName(),
                                            member.role(),
                                            member.lastReadSequence()
                                    )).toList();

                    var latestMessage = latestMessages.get(conversation.getId());
                    return new ConversationResponse(
                            conversation.getId(),
                            conversation.getType(),
                            conversation.getTitle(),
                            conversation.getCreatedBy(),
                            conversation.getCreatedAt(),
                            memberResponses,
                            latestMessage == null ? null : (String) latestMessage[1],
                            latestMessage == null ? null : (java.time.Instant) latestMessage[2],
                            unreadCounts.getOrDefault(conversation.getId(), 0L)
                    );
                }).toList();
    }

    @Transactional
    public ConversationResponse addMember(
            UUID actorId,
            UUID conversationId,
            AddMemberRequest request
    ) {
        membershipService.requireManager(conversationId, actorId);

        var conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));

        if (conversation.getType().equals(ConversationType.DIRECT)) {
            throw new ConflictException(
                    "Create a group conversation instead of adding to a direct conversation"
            );
        }

        if (!userAccountRepository.existsById(request.userId())) {
            throw new NotFoundException("User not found");
        }

        if (convMemberRepository.existsByConversationIdAndUserId(conversationId, request.userId())) {
            throw new ConflictException("User is already a member");
        }

        var newMember = new ConversationMember(conversationId, request.userId(), request.role());

        convMemberRepository.save(newMember);

        var joinedUser = userAccountRepository.findById(request.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));

        var recipientIds = convMemberRepository.
                findAllByConversationId(conversationId).stream()
                .map(ConversationMember::getUserId).toList();

        messageService.sendSystemMessage(
                actorId,
                conversationId,
                joinedUser.getDisplayName() + " joined",
                recipientIds
        );

        var response = toResponse(conversation, actorId);

        conversationEventService.conversationChangedForMembers(
                recipientIds,
                conversationId,
                actorId,
                EventType.CONVERSATION_UPDATED,
                response
        );

        return response;
    }

    @Transactional
    public ConversationResponse removeMember(
            UUID actorId,
            UUID conversationId,
            UUID memberUserId
    ) {
        membershipService.requireManager(conversationId, actorId);

        var conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));

        if (conversation.getType().equals(ConversationType.DIRECT)) {
            throw new ConflictException(
                    "Direct conversation do not support member removal"
            );
        }

        if (memberUserId.equals(actorId)) {
            throw new ConflictException(
                    "Use delete conversation to leave for yourself"
            );
        }

        var targetMember =
                convMemberRepository.findByConversationIdAndUserId(conversationId, memberUserId)
                        .orElseThrow(() -> new NotFoundException("Member not found"));

        if (targetMember.getRole() == MemberRole.OWNER) {
            throw new ConflictException(
                    "Owner cannot be removed from group"
            );
        }

        var actor = userAccountRepository.findById(actorId)
                .orElseThrow(() -> new NotFoundException("Actor not found"));

        var removedUser = userAccountRepository.findById(memberUserId)
                .orElseThrow(() -> new NotFoundException("User not found"));

        convMemberRepository.delete(targetMember);

        receiptService.recalculateForRemovedMember(
                conversationId,
                memberUserId
        );

        var recipientIds = convMemberRepository.findAllByConversationId(conversationId).stream()
                .map(ConversationMember::getUserId).toList();

        messageService.sendSystemMessage(
                actorId,
                conversationId,
                actor.getDisplayName() + " removed " + removedUser.getDisplayName(),
                recipientIds
        );

        conversationEventService.memberRemoved(
                memberUserId,
                conversationId,
                actorId
        );

        var response = toResponse(conversation, actorId);

        conversationEventService.conversationChangedForMembers(
                recipientIds,
                conversationId,
                actorId,
                EventType.CONVERSATION_UPDATED,
                response
        );

        return response;
    }

    @Transactional
    public ConversationResponse update(
            UUID actorId,
            UUID conversationId,
            UpdateConversationRequest request
    ) {
        membershipService.requireManager(conversationId, actorId);

        var conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));

        if (conversation.getType().equals(ConversationType.DIRECT)) {
            throw new ConflictException(
                    "Only group conversations can be updated"
            );
        }

        conversation.rename(request.title());

        var actor = userAccountRepository.findById(actorId)
                .orElseThrow(() -> new NotFoundException("Actor not found"));

        var recipientIds = convMemberRepository.findAllByConversationId(conversationId).stream()
                .map(ConversationMember::getUserId).toList();

        messageService.sendSystemMessage(
                actorId,
                conversationId,
                actor.getDisplayName()
                        + " changed the group name to "
                        + conversation.getTitle(),
                recipientIds
        );

        var response = toResponse(conversation, actorId);

        conversationEventService.conversationChangedForMembers(
                recipientIds,
                conversationId,
                actorId,
                EventType.CONVERSATION_UPDATED,
                response
        );

        return response;
    }

    @Transactional
    public void deleteForUser(
            UUID actorId,
            UUID conversationId,
            boolean permanent
    ) {
        var actor = membershipService.requireMember(conversationId, actorId);

        var conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));

        if (permanent
                && (
                conversation.getType() != ConversationType.GROUP
                        || actor.getRole() != MemberRole.OWNER
        )) {
            throw new ConflictException(
                    "Permanent delete is only available to the group owner"
            );
        }

        if (permanent) {
            var members = convMemberRepository.findAllByConversationId(conversationId);

            for (var member : members) {
                conversationEventService.conversationRemoved(
                        member.getUserId(),
                        conversationId,
                        actorId,
                        true
                );
            }

            conversationRepository.deleteById(conversationId);

            return;
        }

        convMemberRepository.delete(actor);

        conversationEventService.conversationRemoved(
                actorId,
                conversationId,
                actorId,
                false
        );

    }

    private Optional<Conversation> findDuplicateDirectConversation(
            LinkedHashSet<UUID> memberIds
    ) {
        return conversationRepository.findExistingDirectConversation(ConversationType.DIRECT, memberIds);
    }

    private ConversationResponse toResponse(Conversation conversation, UUID userId) {
        var memberResponses = convMemberRepository.findMemberResponses(conversation.getId());

        var latestMessage = messageRepository
                .findTopByConversationIdOrderBySequenceNumberDesc(conversation.getId())
                .orElse(null);

        return new ConversationResponse(
                conversation.getId(),
                conversation.getType(),
                conversation.getTitle(),
                conversation.getCreatedBy(),
                conversation.getCreatedAt(),
                memberResponses,
                latestMessage == null ? null : latestMessage.getContent(),
                latestMessage == null ? null : latestMessage.getCreatedAt(),
                messageRepository.countUnreadMessages(userId, conversation.getId(), MessageType.TEXT)
        );
    }
}
