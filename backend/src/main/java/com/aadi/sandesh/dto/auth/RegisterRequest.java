package com.aadi.sandesh.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 80) String displayName,
        @NotBlank @Size(min = 3, max = 40)
        @Pattern(regexp = "^[a-zA-Z0-9_]{3,40}$", message = "Use 3–40 letters, numbers, or underscores")
        String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 10, max = 72) String password
) {
}
