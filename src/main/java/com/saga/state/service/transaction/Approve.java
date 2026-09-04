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
//public class Approve implements Transition<TransferDto> {
//
//    public static final String NAME = "approve";
//
//    @Override
//    public String getName() {
//        return NAME;
//    }
//
//    @Override
//    public TransferStatus getTargetStatus() {
//        return null;
//    }
//
//
//    @Override
//    public TransferStatus applyProcessing(TransferDto transferDto) {
//        log.info("Transfer is transitioning to approved state {}, {}",NAME, transferDto.getId());
//
//        if (transferDto.getType().equalsIgnoreCase("business") && StringUtils.isNotBlank(transferDto.getIban())) {
//            throw new IllegalArgumentException("IBAN is too short for business account");
//        }
//        return null;
//    }
//}
