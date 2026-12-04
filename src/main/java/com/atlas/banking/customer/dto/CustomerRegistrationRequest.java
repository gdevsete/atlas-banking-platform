package com.atlas.banking.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CustomerRegistrationRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 150)
        String fullName,

        @NotBlank(message = "CPF is required")
        @Pattern(
                regexp = "^[0-9]{11}$",
                message = "CPF must contain 11 digits"
        )
        String cpf,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address.")
        @Size(max = 180)
        String email,

        @Size(max = 20)
        String phone,

        @Past(message = "Date of birth must be in the past")
        LocalDate birthDate,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72,
                message = "Password must be between 8 and 72 characters")
        String password

) {
}
