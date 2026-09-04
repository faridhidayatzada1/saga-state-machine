package com.saga.state.service.transaction;

import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.rest.mock.BankTransactionDto;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferServiceHttpCall;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.Transition;
import io.micrometer.common.util.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.net.http.HttpResponse;

@Slf4j
@Component
@RequiredArgsConstructor
public class DecreaseAccountSourceBalance implements Transition<TransferDto> {

    private final TransferServiceHttpCall httpCall;

    public static final String NAME = "decrease-source-balance";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public TransferStatus getTargetStatus() {
        return TransferStatus.SOURCE_BALANCE_DECREASED;
    }


    @Override
    public String applyProcessing(TransferDto transferDto) {
        log.info("Decrease source account balance {} {}",NAME, transferDto.getId());
        BankTransactionDto decreaseBalance = new BankTransactionDto();
        decreaseBalance.setIban(transferDto.getSourceIban());
        decreaseBalance.setAmount(transferDto.getAmount());
        decreaseBalance.setIdempotencyId(transferDto.getIdempotencyKey()+"dec");
        final HttpResponse<TransferResponseDto> response = httpCall.executeHttpCall(decreaseBalance);
        if (response.statusCode() == 200) {
            return IncreaseTargetAccountBalance.NAME;
        }
        return IncreaseTargetAccountBalance.NAME;
    }
}
