package com.atlas.banking.account.repository;

import com.atlas.banking.account.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByAccountNumber(String accountNumber);

    List<Account> findAllByCustomerId(UUID customerId);

    boolean existsByAccountNumber(String accountNumber);

    @Query(
            value = """
            SELECT balance
            FROM account_balances
            WHERE account_id = :accountId
            """,
            nativeQuery = true
    )
    Optional<AccountBalanceProjection> findBalanceByAccountId(
            @Param("accountId") UUID accountId
    );
}