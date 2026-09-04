//package com.saga.state.service.transaction;
//
//import com.saga.state.service.TransferStatus;
//import com.saga.state.service.TransferDto;
//import com.saga.state.service.Transition;
//import io.micrometer.common.util.StringUtils;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.stereotype.Component;
//
//@Slf4j
//@Component
//public class Submit implements Transition<TransferDto> {
//
//    public static final String NAME = "submit";
//
//    @Override
//    public String getName() {
//        return NAME;
//    }
//
//    @Override
//    public TransferStatus applyProcessing(TransferDto transferDto) {
//        log.info("Transfer is transitioning to in review state {}, {}",NAME, transferDto.getId());
//        if (StringUtils.isNotBlank(transferDto.getIban()) && transferDto.getIban().length() < 6) {
//            throw new IllegalArgumentException("IBAN is too short");
//        }
//        return null;
//    }
//}