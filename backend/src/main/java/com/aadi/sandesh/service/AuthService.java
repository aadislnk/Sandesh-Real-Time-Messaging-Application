package com.aadi.sandesh.service;

import com.aadi.sandesh.domain.UserAccount;
import com.aadi.sandesh.dto.auth.AuthResponse;
import com.aadi.sandesh.dto.auth.LoginRequest;
import com.aadi.sandesh.dto.auth.RegisterRequest;
import com.aadi.sandesh.exception.ConflictException;
import com.aadi.sandesh.exception.UnauthorizedException;
import com.aadi.sandesh.repository.UserAccountRepository;
import com.aadi.sandesh.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userAccountRepository.existsByEmailIgnoreCase(request.email())) {
            throw new ConflictException("An account with this email already exists.");
        }
        if (userAccountRepository.existsByUsernameIgnoreCase(request.username())) {
            throw new ConflictException("An account with this username already exists.");
        }

        var user = userAccountRepository.save(
                new UserAccount(
                        request.displayName(),
                        request.username(),
                        request.email(),
                        passwordEncoder.encode(request.password())
                )
        );

        return response(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        var identity = request.email().strip();
        var user = userAccountRepository.findByEmailIgnoreCase(identity)
                .or(() -> userAccountRepository.findByUsernameIgnoreCase(identity))
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password."));

        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password.");
        }
        return response(user);
    }

    private AuthResponse response(UserAccount user) {
        var token = jwtService.issue(user);
        return new AuthResponse(token.value(), "Bearer", token.expiresAt(),
                user.getId(), user.getDisplayName(), user.getUsername(), user.getEmail());
    }
}
