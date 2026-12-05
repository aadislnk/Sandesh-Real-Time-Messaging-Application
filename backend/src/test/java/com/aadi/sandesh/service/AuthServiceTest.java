package com.aadi.sandesh.service;

import com.aadi.sandesh.dto.auth.RegisterRequest;
import com.aadi.sandesh.exception.ConflictException;
import com.aadi.sandesh.repository.UserAccountRepository;
import com.aadi.sandesh.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock
    private UserAccountRepository userAccountRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userAccountRepository, passwordEncoder, jwtService);
    }

    @Test
    void registrationRejectsAnExistingUsernameWithoutCreatingAnAccount() {
        var request = new RegisterRequest("New User", "AlreadyTaken", "new@example.com", "SafePassword123");
        when(userAccountRepository.existsByEmailIgnoreCase(request.email())).thenReturn(false);
        when(userAccountRepository.existsByUsernameIgnoreCase(request.username())).thenReturn(true);

        assertThrows(ConflictException.class, () -> authService.register(request));

        verify(userAccountRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
