package com.atlas.banking.customer.service;

import com.atlas.banking.audit.AuditService;
import com.atlas.banking.account.entity.Account;
import com.atlas.banking.account.repository.AccountRepository;
import com.atlas.banking.auth.entity.User;
import com.atlas.banking.auth.repository.UserRepository;
import com.atlas.banking.common.enums.AccountType;
import com.atlas.banking.common.enums.UserRole;
import com.atlas.banking.customer.dto.CustomerRegistrationRequest;
import com.atlas.banking.customer.dto.CustomerRegistrationResponse;
import com.atlas.banking.customer.dto.CustomerProfileResponse;
import com.atlas.banking.customer.entity.Customer;
import com.atlas.banking.customer.repository.CustomerRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.Locale;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final AuditService auditService;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    private static final SecureRandom RANDOM = new SecureRandom();

    public CustomerService(
            AuditService auditService,
            CustomerRepository customerRepository,
            UserRepository userRepository,
            AccountRepository accountRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.auditService = auditService;
        this.customerRepository = customerRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public CustomerRegistrationResponse register(
            CustomerRegistrationRequest request
    ) {

        String cpf = request.cpf();
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (!isValidCpf(cpf)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid CPF."
            );
        }

        if (customerRepository.existsByCpf(cpf)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CPF is already registered."
            );
        }

        if (customerRepository.existsByEmail(email)
                || userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email is already registered."
            );
        }

        // 1. Create customer
        Customer customer = new Customer();

        customer.setFullName(request.fullName().trim());
        customer.setCpf(cpf);
        customer.setEmail(email);
        customer.setPhone(request.phone());
        customer.setBirthDate(request.birthDate());

        customer = customerRepository.saveAndFlush(customer);

        // 2. Create user
        User user = new User();

        user.setCustomer(customer);
        user.setEmail(email);
        user.setPasswordHash(
                passwordEncoder.encode(request.password())
        );
        user.setRole(UserRole.CUSTOMER);
        user.setEnabled(true);

        userRepository.saveAndFlush(user);

        // 3. Create bank account
        Account account = new Account();

        account.setCustomer(customer);
        account.setAgency("0001");
        account.setAccountNumber(generateAccountNumber());
        account.setAccountType(AccountType.CHECKING);

        account = accountRepository.saveAndFlush(account);

        auditService.record(email, "CUSTOMER_REGISTERED", "CUSTOMER", customer.getId(),
                java.util.Map.of("accountId", account.getId().toString()));

        // 4. Return the response
        return new CustomerRegistrationResponse(
                customer.getId(),
                customer.getFullName(),
                customer.getEmail(),
                account.getId(),
                account.getAgency(),
                account.getAccountNumber(),
                account.getAccountType(),
                account.getStatus()
        );
    }

    @Transactional(readOnly = true)
    public CustomerProfileResponse getProfile(String email) {
        Customer customer = customerRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Customer not found."
                ));
        return new CustomerProfileResponse(
                customer.getId(), customer.getFullName(), customer.getEmail(),
                customer.getPhone(), customer.getBirthDate(), customer.getStatus()
        );
    }

    private String generateAccountNumber() {

        for (int attempt = 0; attempt < 20; attempt++) {

            String number = String.valueOf(
                    10_000_000 + RANDOM.nextInt(90_000_000)
            );

            if (!accountRepository.existsByAccountNumber(number)) {
                return number;
            }
        }

        throw new IllegalStateException(
                "Could not generate an available account number."
        );
    }

    private boolean isValidCpf(String cpf) {

        if (cpf == null || !cpf.matches("[0-9]{11}")) {
            return false;
        }

        if (cpf.chars().distinct().count() == 1) {
            return false;
        }

        int sum = 0;

        for (int i = 0; i < 9; i++) {
            sum += (cpf.charAt(i) - '0') * (10 - i);
        }

        int firstDigit = 11 - (sum % 11);

        if (firstDigit >= 10) {
            firstDigit = 0;
        }

        if (firstDigit != cpf.charAt(9) - '0') {
            return false;
        }

        sum = 0;

        for (int i = 0; i < 10; i++) {
            sum += (cpf.charAt(i) - '0') * (11 - i);
        }

        int secondDigit = 11 - (sum % 11);

        if (secondDigit >= 10) {
            secondDigit = 0;
        }

        return secondDigit == cpf.charAt(10) - '0';
    }
}
