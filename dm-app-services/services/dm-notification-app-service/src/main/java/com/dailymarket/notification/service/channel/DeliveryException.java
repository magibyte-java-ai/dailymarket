package com.dailymarket.notification.service.channel;

/**
 * A provider refused or failed a message. {@code retryable} false means trying again can't help (invalid address,
 * unregistered device, rejected content): the delivery is marked failed at once.
 */
public class DeliveryException extends RuntimeException {

    private final boolean retryable;

    public DeliveryException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    public static DeliveryException permanent(String message) {
        return new DeliveryException(message, false, null);
    }

    public static DeliveryException permanent(String message, Throwable cause) {
        return new DeliveryException(message, false, cause);
    }

    public static DeliveryException temporary(String message, Throwable cause) {
        return new DeliveryException(message, true, cause);
    }

    /** HTTP-style classification: 4xx other than 408/429 is permanent. */
    public static boolean retryableStatus(int status) {
        return status == 408 || status == 429 || status >= 500 || status <= 0;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
