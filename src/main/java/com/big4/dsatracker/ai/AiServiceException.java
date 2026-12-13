package com.big4.dsatracker.ai;

// Thrown when the AI provider (Gemini) cannot answer: bad/missing API key, quota, network, timeout.
// AiExceptionHandler turns it into a 503 response.
public class AiServiceException extends RuntimeException {
    public AiServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
