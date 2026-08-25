package com.saga.state.service.transaction;

import com.saga.state.rest.mock.BankTransactionDto;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferServiceHttpCall;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.Transition;
import io.micrometer.common.util.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.net.http.HttpResponse;

@Slf4j
@RequiredArgsConstructor
public class DecreaseAccountSourceBalance implements Transition<TransferDto> {

    private final TransferServiceHttpCall httpCall;

    public static final String NAME = "approve";

    @Override
    public String getName() {
        return NAME;
    }


    @Override
    public TransferStatus applyProcessing(TransferDto transferDto) {
        log.info("Transaction is transitioning to approved state {}, {}",NAME, transferDto.getId());
        BankTransactionDto decreaseBalance = new BankTransactionDto();
        decreaseBalance.setIban(transferDto.getSourceIban());
        decreaseBalance.setAmount((-1)*transferDto.getAmount());
        decreaseBalance.setIdempotencyId(transferDto.getIdempotencyKey()+"dec");
        final HttpResponse<String> response = httpCall.executeHttpCall(decreaseBalance);
        if (response.statusCode() != 200) {
            return TransferStatus.SOURCE_BALANCE_INCREASED;
        }
        return TransferStatus.IN_PROGRESS;
    }
}
