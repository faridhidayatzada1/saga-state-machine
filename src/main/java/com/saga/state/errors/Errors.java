package com.saga.state.errors;


import org.springframework.http.HttpStatus;

public enum Errors implements ErrorResponse {
    ACCOUNT_NOT_FOUND("Transaction not found", HttpStatus.NOT_FOUND, "Transaction with {id} not found"),
    INVALID_ACCOUNT_STATUS("Invalid account status", HttpStatus.BAD_REQUEST, "Transaction with {id} has invalid status"),
    ACCOUNT_CANT_MAKE_TRANSACTION("Transaction cannot make transaction", HttpStatus.BAD_REQUEST, "Transaction with {id} cannot make the specified transaction");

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
        return null;
    }



}
