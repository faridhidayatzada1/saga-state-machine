//package com.saga.state.service.transaction;
//
//import com.saga.state.service.TransferStatus;
//import com.saga.state.service.TransferDto;
//import com.saga.state.service.Transition;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.stereotype.Component;
//
//@Slf4j
//@Component
//public class Reject implements Transition<TransferDto> {
//
//    public static final String NAME = "reject";
//
//    @Override
//    public String getName() {
//        return NAME;
//    }
//
//    @Override
//        public TransferStatus applyProcessing(TransferDto transferDto) {
//        log.info("Transfer is transitioning to rejected state {}, {}",NAME, transferDto.getId());
//        return null;
//    }
//}
