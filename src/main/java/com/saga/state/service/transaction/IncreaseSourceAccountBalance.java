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
public class IncreaseSourceAccountBalance implements Transition<TransferDto> {

    private final TransferServiceHttpCall httpCall;
    public static final String NAME = "increase-source-balance";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public TransferStatus getTargetStatus() {
        return TransferStatus.SOURCE_BALANCE_INCREASED;
    }


    @Override
    public String applyProcessing(TransferDto transferDto) {
        log.info("Increasing is transitioning to approved state {}, {}",NAME, transferDto.getId());
        BankTransactionDto increaseBalance = new BankTransactionDto();
        increaseBalance.setIban(transferDto.getTargetIban());
        increaseBalance.setAmount(transferDto.getAmount());
        increaseBalance.setIdempotencyId(transferDto.getIdempotencyKey()+"dec");
        final HttpResponse<TransferResponseDto> response = httpCall.executeHttpCall(increaseBalance);
        if (response.statusCode() != 200) {
            return null;
        }
        return null;
    }
}
