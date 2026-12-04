
package com.atlas.banking.auth.service;

import com.atlas.banking.auth.dto.LoginRequest;
import com.atlas.banking.auth.dto.LoginResponse;
import com.atlas.banking.auth.entity.User;
import com.atlas.banking.auth.repository.UserRepository;
import com.atlas.banking.security.JwtService;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtService jwtService;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            JwtService jwtService
    ) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        try {
            Authentication authentication =
                    authenticationManager.authenticate(
                            new UsernamePasswordAuthenticationToken(
                                    email,
                                    request.password()
                            )
                    );

            User user = userRepository.findByEmail(
                    authentication.getName()
            ).orElseThrow(() ->
                    new BadCredentialsException(
                            "Invalid credentials."
                    )
            );

            String token = jwtService.generateAccessToken(
                    user.getEmail(),
                    user.getRole().name()
            );

            return new LoginResponse(
                    token,
                    "Bearer",
                    jwtService.getExpiration(),
                    user.getEmail()
            );

        } catch (AuthenticationException exception) {
            throw new BadCredentialsException(
                    "Email or password is incorrect."
            );
        }
    }
}
