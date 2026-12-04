package com.atlas.banking.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class PasswordEncoderTest {

    @Test
    void bcryptHashVerifiesOnlyTheOriginalPassword() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);

        String hash = encoder.encode("study-password");

        assertTrue(hash.matches("^\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}$"));
        assertTrue(encoder.matches("study-password", hash));
        assertFalse(encoder.matches("another-password", hash));
    }
}
