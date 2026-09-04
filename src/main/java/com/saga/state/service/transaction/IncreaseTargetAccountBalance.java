package com.saga.state.service.transaction;

import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.rest.mock.BankTransactionDto;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferServiceHttpCall;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.Transition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.http.HttpResponse;

@Slf4j
@Component
@RequiredArgsConstructor
public class IncreaseTargetAccountBalance implements Transition<TransferDto> {

    private final TransferServiceHttpCall httpCall;

    public static final String NAME = "increase-target-account-balance";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public TransferStatus getTargetStatus() {
        return TransferStatus.TARGET_BALANCE_INCREASED;
    }


    @Override
    public String applyProcessing(TransferDto transferDto) {
        log.info("Increase target account balance {} {}",NAME, transferDto.getId());
        BankTransactionDto increasedTargetBalance = new BankTransactionDto();
        increasedTargetBalance.setIban(transferDto.getTargetIban());
        increasedTargetBalance.setAmount(transferDto.getAmount());
        increasedTargetBalance.setIdempotencyId(transferDto.getIdempotencyKey()+"inc");
        final HttpResponse<TransferResponseDto> response = httpCall.executeHttpCall(increasedTargetBalance);
        if (response.statusCode() != 200) {
            return null;
        }
        return "success";
    }
}
