package com.aadi.sandesh.controller;

import com.aadi.sandesh.dto.conversation.AddMemberRequest;
import com.aadi.sandesh.dto.conversation.ConversationResponse;
import com.aadi.sandesh.dto.conversation.CreateConversationRequest;
import com.aadi.sandesh.dto.conversation.UpdateConversationRequest;
import com.aadi.sandesh.service.ConversationService;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;


@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {
    private final ConversationService conversationService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationResponse created(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CreateConversationRequest createConversationRequest
    ) {
        return conversationService.create(userId, createConversationRequest);
    }

    @GetMapping("/{conversationId}")
    public ConversationResponse get(
            @AuthenticationPrincipal UUID userId,
            @PathVariable("conversationId") UUID conversationId
    ) {
        return conversationService.get(userId, conversationId);
    }

    @GetMapping
    public List<ConversationResponse> list(@AuthenticationPrincipal UUID userId) {
        return conversationService.list(userId);
    }

    @PostMapping("/{conversationId}/members")
    public ConversationResponse addMember(
            @AuthenticationPrincipal UUID userId,
            @PathVariable("conversationId") UUID conversationId,
            @Valid @RequestBody AddMemberRequest request
    ) {
        return conversationService.addMember(userId, conversationId, request);
    }

    @DeleteMapping("/{conversationId}/members/{userId}")
    public ConversationResponse removeMember(
            @AuthenticationPrincipal UUID currentUserId,
            @PathVariable("conversationId") UUID conversationId,
            @PathVariable("userId") UUID userId
    ) {
        return conversationService.removeMember(currentUserId, conversationId, userId);
    }

    @PatchMapping("/{conversationId}")
    public ConversationResponse update(
            @AuthenticationPrincipal UUID currentUserId,
            @PathVariable("conversationId") UUID conversationId,
            @Valid @RequestBody UpdateConversationRequest request
    ) {
        return conversationService.update(currentUserId, conversationId, request);
    }

    @DeleteMapping("/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal UUID userId,
            @PathVariable("conversationId") UUID conversationId,
            @RequestParam(
                    name = "permanent",
                    defaultValue = "false"
            ) boolean permanent
    ) {
        conversationService.deleteForUser(
                userId,
                conversationId,
                permanent
        );
    }
}
