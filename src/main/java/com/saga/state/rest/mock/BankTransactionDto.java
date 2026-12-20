package com.saga.state.rest.mock;

import lombok.Data;

import java.math.BigDecimal;

/**
 * A balance change request sent to the bank.
 * {@code amount} is a <b>signed delta</b>: negative debits the account, positive credits it.
 */
@Data
public class BankTransactionDto {

    private String idempotencyId;
    private String iban;
    private BigDecimal amount;

    public static BankTransactionDto of(String idempotencyId, String iban, BigDecimal signedAmount) {
        BankTransactionDto dto = new BankTransactionDto();
        dto.setIdempotencyId(idempotencyId);
        dto.setIban(iban);
        dto.setAmount(signedAmount);
        return dto;
    }
}
