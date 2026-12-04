package com.atlas.banking.auth;

import com.atlas.banking.auth.dto.LoginRequest;
import com.atlas.banking.auth.dto.LoginResponse;
import com.atlas.banking.auth.entity.User;
import com.atlas.banking.auth.repository.UserRepository;
import com.atlas.banking.auth.service.AuthService;
import com.atlas.banking.common.enums.UserRole;
import com.atlas.banking.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private AuthenticationManager authenticationManager;
    private UserRepository userRepository;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        authenticationManager = mock(AuthenticationManager.class);
        userRepository = mock(UserRepository.class);
        jwtService = mock(JwtService.class);
        authService = new AuthService(authenticationManager, userRepository, jwtService);
    }

    @Test
    void loginNormalizesEmailAndReturnsJwt() {
        String email = "customer@example.com";
        User user = new User();
        user.setEmail(email);
        user.setRole(UserRole.CUSTOMER);
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                email, null, java.util.List.of()
        );
        when(authenticationManager.authenticate(any())).thenReturn(authentication);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(jwtService.generateAccessToken(email, "CUSTOMER")).thenReturn("test-jwt");
        when(jwtService.getExpiration()).thenReturn(900L);

        LoginResponse response = authService.login(new LoginRequest(" Customer@Example.COM ", "secure-password"));

        assertEquals("test-jwt", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(email, response.email());
        verify(authenticationManager).authenticate(argThat(token ->
                email.equals(token.getPrincipal()) && "secure-password".equals(token.getCredentials())
        ));
    }

    @Test
    void loginHidesAuthenticationFailureBehindGenericMessage() {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("detail must not escape"));

        BadCredentialsException error = assertThrows(BadCredentialsException.class,
                () -> authService.login(new LoginRequest("customer@example.com", "incorrect")));

        assertEquals("Email or password is incorrect.", error.getMessage());
        verifyNoInteractions(userRepository, jwtService);
    }
}
