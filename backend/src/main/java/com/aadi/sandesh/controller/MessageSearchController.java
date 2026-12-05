package com.aadi.sandesh.controller;

import com.aadi.sandesh.dto.message.MessageSearchResultResponse;
import com.aadi.sandesh.service.MessageSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageSearchController {

    private final MessageSearchService messageSearchService;

    @GetMapping("/search")
    public List<MessageSearchResultResponse> search(
            @AuthenticationPrincipal UUID userId,
            @RequestParam String q,
            @RequestParam(defaultValue = "50") int size
    ) {
        return messageSearchService.search(
                userId, q, size
        );
    }
}
