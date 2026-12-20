package com.saga.state.service;

import java.util.List;

public interface TransitionService {

    /**
     * Runs one step of the saga for the given transfer and persists the resulting status.
     *
     * @throws com.saga.state.errors.ApplicationException if the transfer does not exist, the step
     *         is not allowed in its current status, or it was modified concurrently
     */
    TransferDto apply(Long transferId, TransitionType type);

    List<TransitionType> getAllowedTransitions(Long transferId);
}
