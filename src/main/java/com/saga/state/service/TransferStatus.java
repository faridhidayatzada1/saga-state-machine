package com.saga.state.service;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * States of a transfer saga and the single source of truth for the state graph.
 *
 * <pre>
 *  CREATED ──DECREASE_SOURCE_BALANCE──► SOURCE_BALANCE_DECREASED ──INCREASE_TARGET_BALANCE──► COMPLETED
 *     │ (bank rejected)                          │ (bank rejected)
 *     ▼                                          ▼
 *   FAILED                                COMPENSATING ──INCREASE_SOURCE_BALANCE──► COMPENSATED
 * </pre>
 *
 * <ul>
 *   <li>{@code FAILED}: nothing was moved, so there is nothing to undo.</li>
 *   <li>{@code COMPENSATED}: the source was debited, the target credit was rejected and the money
 *       has been returned to the source.</li>
 *   <li>{@code COMPENSATING} is persisted before the refund is attempted so a crash can never lose
 *       the fact that a refund is owed.</li>
 * </ul>
 */
public enum TransferStatus {

    CREATED(TransitionType.DECREASE_SOURCE_BALANCE),
    SOURCE_BALANCE_DECREASED(TransitionType.INCREASE_TARGET_BALANCE),
    COMPENSATING(TransitionType.INCREASE_SOURCE_BALANCE),

    COMPLETED,
    COMPENSATED,
    FAILED;

    /** The step that moves a transfer out of this state; {@code null} for terminal states. */
    private final TransitionType nextTransition;

    TransferStatus() {
        this(null);
    }

    TransferStatus(TransitionType nextTransition) {
        this.nextTransition = nextTransition;
    }

    /** The states a saga still has work to do in, i.e. the ones that can get stuck. */
    public static Set<TransferStatus> nonTerminal() {
        Set<TransferStatus> result = EnumSet.allOf(TransferStatus.class);
        result.removeIf(TransferStatus::isTerminal);
        return result;
    }

    /** The source has been debited and the money has neither arrived nor been returned yet. */
    public boolean hasMoneyInFlight() {
        return this == SOURCE_BALANCE_DECREASED || this == COMPENSATING;
    }

    public boolean isTerminal() {
        return nextTransition == null;
    }

    public Optional<TransitionType> getNextTransition() {
        return Optional.ofNullable(nextTransition);
    }

    /** Steps allowed in this state (empty for terminal states). */
    public List<TransitionType> getAllowedTransitions() {
        return getNextTransition().map(List::of).orElseGet(List::of);
    }

    /** States this state may legally move to. The graph is acyclic, so a saga always terminates. */
    public Set<TransferStatus> successors() {
        return switch (this) {
            case CREATED -> EnumSet.of(SOURCE_BALANCE_DECREASED, FAILED);
            case SOURCE_BALANCE_DECREASED -> EnumSet.of(COMPLETED, COMPENSATING);
            case COMPENSATING -> EnumSet.of(COMPENSATED);
            case COMPLETED, COMPENSATED, FAILED -> EnumSet.noneOf(TransferStatus.class);
        };
    }

    public boolean canMoveTo(TransferStatus target) {
        return target != null && successors().contains(target);
    }
}
