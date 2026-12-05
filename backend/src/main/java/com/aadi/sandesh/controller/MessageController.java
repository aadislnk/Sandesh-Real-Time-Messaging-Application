package com.aadi.sandesh.controller;

import com.aadi.sandesh.dto.message.*;
import com.aadi.sandesh.service.MessageQueryService;
import com.aadi.sandesh.service.MessageService;
import com.aadi.sandesh.service.ReceiptService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/conversations/{conversationId}/messages")
@RequiredArgsConstructor
public class MessageController {
    private final MessageService messageService;
    private final ReceiptService receiptService;
    private final MessageQueryService messageQueryService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MessageResponse send(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID conversationId,
            @Valid @RequestBody SendMessageRequest request
    ) {
        return messageService.send(userId, conversationId, request);
    }

    @GetMapping
    public MessagePageResponse sync(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID conversationId,
            @RequestParam(defaultValue = "0") long afterSequence,
            @RequestParam(defaultValue = "50") int size
    ) {
        return messageQueryService.getMessages(
                userId, conversationId, afterSequence, size
        );
    }

    @PostMapping("/{messageId}/receipts")
    public ReceiptResponse receipt(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID conversationId,
            @PathVariable UUID messageId,
            @Valid @RequestBody ReceiptRequest request
    ) {
        return receiptService.acknowledge(
                userId, conversationId, messageId, request
        );
    }
}
