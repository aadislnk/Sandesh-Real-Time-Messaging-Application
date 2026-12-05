package com.aadi.sandesh.controller;

import com.aadi.sandesh.dto.user.UserResponse;
import com.aadi.sandesh.service.UserDirectoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserDirectoryService userDirectoryService;

    @GetMapping
    public List<UserResponse> list(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(defaultValue = "") String q
    ) {
        return userDirectoryService.searchUsers(
                userId,
                q
        );
    }
}
