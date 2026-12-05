package com.aadi.sandesh.controller;

import com.aadi.sandesh.dto.connection.ConnectionRequestResponse;
import com.aadi.sandesh.dto.connection.ConnectionStateResponse;
import com.aadi.sandesh.service.ConnectionRequestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/connections/requests")
@RequiredArgsConstructor
public class ConnectionRequestController {
    private final ConnectionRequestService connectionRequestService;

    @PostMapping
    public ConnectionStateResponse send(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody SendConnectionRequest request) {
        return connectionRequestService.send(userId, request.userId());
    }

    @GetMapping("/incoming")
    public List<ConnectionRequestResponse> incoming(@AuthenticationPrincipal UUID userId) {
        return connectionRequestService.incoming(userId);
    }

    @GetMapping("/outgoing")
    public List<ConnectionRequestResponse> outgoing(@AuthenticationPrincipal UUID userId) {
        return connectionRequestService.outgoing(userId);
    }

    @PostMapping("/{requestId}/accept")
    public ConnectionStateResponse accept(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID requestId) {
        return connectionRequestService.accept(userId, requestId);
    }

    @PostMapping("/{requestId}/reject")
    public ConnectionStateResponse reject(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID requestId) {
        return connectionRequestService.reject(userId, requestId);
    }

    @DeleteMapping("/{requestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID requestId) {
        connectionRequestService.cancel(userId, requestId);
    }

    public record SendConnectionRequest(@NotNull UUID userId) {
    }
}
