package com.atlas.banking.config;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.CharBuffer;
import java.util.Arrays;

public class PasswordGenerator {

    public static void main(String[] args) {
        java.io.Console console = System.console();
        if (console == null) {
            throw new IllegalStateException("Run this utility in an interactive terminal.");
        }

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
        char[] password = console.readPassword("Password to hash with BCrypt: ");
        try {
            System.out.println(encoder.encode(CharBuffer.wrap(password)));
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}
