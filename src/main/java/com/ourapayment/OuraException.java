package com.ourapayment;

/** Raised for every non-2xx API response and transport failure. */
public class OuraException extends RuntimeException {
    private final String code;
    private final int status; // HTTP status, or 0 for connection errors
    private final transient Object details;
    private final String requestId;

    public OuraException(String code, String message, int status) {
        this(code, message, status, null, null);
    }

    public OuraException(String code, String message, int status, Object details, String requestId) {
        super(message);
        this.code = code;
        this.status = status;
        this.details = details;
        this.requestId = requestId;
    }

    public String getCode() {
        return code;
    }

    public int getStatus() {
        return status;
    }

    public Object getDetails() {
        return details;
    }

    public String getRequestId() {
        return requestId;
    }
}
