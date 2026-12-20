package com.saga.state.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TransferStatusTest {

    @Test
    void terminalStatesHaveNoNextTransitionAndNoSuccessors() {
        for (TransferStatus status : TransferStatus.values()) {
            assertEquals(status.isTerminal(), status.getNextTransition().isEmpty(), status.name());
            assertEquals(status.isTerminal(), status.successors().isEmpty(), status.name());
            assertEquals(status.isTerminal(), status.getAllowedTransitions().isEmpty(), status.name());
        }
        assertEquals(Set.of(TransferStatus.COMPLETED, TransferStatus.COMPENSATED, TransferStatus.FAILED),
                terminalStates());
    }

    @Test
    void graphIsAcyclicSoEverySagaTerminates() {
        for (TransferStatus start : TransferStatus.values()) {
            assertNoCycle(start, new ArrayList<>());
        }
    }

    @Test
    void everyStatusCanReachATerminalState() {
        for (TransferStatus status : TransferStatus.values()) {
            assertTrue(status.isTerminal() || status.successors().stream().anyMatch(s -> s != status),
                    status + " is a dead end");
        }
    }

    @Test
    void everyTransitionTypeIsOwnedByExactlyOneStatus() {
        for (TransitionType type : TransitionType.values()) {
            long owners = EnumSet.allOf(TransferStatus.class).stream()
                    .filter(s -> s.getNextTransition().filter(type::equals).isPresent())
                    .count();
            assertEquals(1, owners, type.name());
        }
    }

    @Test
    void aStatusCannotMoveToItselfOrBackwards() {
        for (TransferStatus status : TransferStatus.values()) {
            assertFalse(status.canMoveTo(status), status.name());
            assertFalse(status.canMoveTo(null));
        }
        assertFalse(TransferStatus.COMPLETED.canMoveTo(TransferStatus.CREATED));
        assertFalse(TransferStatus.COMPENSATING.canMoveTo(TransferStatus.COMPLETED));
        assertTrue(TransferStatus.SOURCE_BALANCE_DECREASED.canMoveTo(TransferStatus.COMPENSATING));
    }

    @Test
    void bankIdempotencyIdsAreStablePerStepAndDistinctAcrossSteps() {
        String a = TransitionType.DECREASE_SOURCE_BALANCE.idempotencyId("k1");
        assertEquals(a, TransitionType.DECREASE_SOURCE_BALANCE.idempotencyId("k1"));
        assertNotEquals(a, TransitionType.INCREASE_TARGET_BALANCE.idempotencyId("k1"));
        assertNotEquals(a, TransitionType.DECREASE_SOURCE_BALANCE.idempotencyId("k2"));
    }

    private static Set<TransferStatus> terminalStates() {
        Set<TransferStatus> result = EnumSet.noneOf(TransferStatus.class);
        for (TransferStatus s : TransferStatus.values()) {
            if (s.isTerminal()) {
                result.add(s);
            }
        }
        return result;
    }

    private static void assertNoCycle(TransferStatus status, List<TransferStatus> path) {
        assertFalse(path.contains(status), "cycle: " + path + " -> " + status);
        path.add(status);
        status.successors().forEach(next -> assertNoCycle(next, path));
        path.remove(path.size() - 1);
    }
}
