package com.saga.state.outbox.event;

/**
 * Account numbers are sensitive and events are copied to many places (broker, consumers, logs), so
 * only a short tail leaves the service.
 */
final class IbanMask {

    private static final String PREFIX = "****";
    private static final int VISIBLE = 4;

    private IbanMask() {
    }

    /** A fixed prefix (the length is not revealed) and at most the last 4 characters, never more than half. */
    static String mask(String iban) {
        int visible = Math.min(VISIBLE, iban.length() / 2);
        return PREFIX + iban.substring(iban.length() - visible);
    }
}
