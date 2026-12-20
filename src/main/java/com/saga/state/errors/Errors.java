package com.saga.state.errors;


import org.springframework.http.HttpStatus;

public enum Errors implements ErrorResponse {
    ACCOUNT_NOT_FOUND("Transfer not found", HttpStatus.NOT_FOUND, "Transfer with {id} not found"),
    INVALID_ACCOUNT_STATUS("Invalid account status", HttpStatus.BAD_REQUEST, "Transfer with {id} has invalid status"),
    ACCOUNT_CANT_MAKE_TRANSACTION("Transfer cannot make transaction", HttpStatus.BAD_REQUEST, "Transfer with {id} cannot make the specified transaction"),
    INVALID_TRANSFER_REQUEST("Invalid transfer request", HttpStatus.BAD_REQUEST, "Invalid transfer request: {reason}"),
    IDEMPOTENCY_KEY_CONFLICT("Idempotency key conflict", HttpStatus.CONFLICT, "Idempotency key {idempotencyKey} was already used with a different request"),
    CONCURRENT_TRANSFER_UPDATE("Concurrent transfer update", HttpStatus.CONFLICT, "Transfer with {id} was modified concurrently");

    String message;
    String key;
    HttpStatus httpStatus;


    Errors(String key, HttpStatus httpStatus, String message) {
        this.message = message;
        this.key = key;
        this.httpStatus = httpStatus;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public String getKey() {
            return key;
    }

    @Override
    public HttpStatus getHttpStatus() {
        return httpStatus;
    }



}
