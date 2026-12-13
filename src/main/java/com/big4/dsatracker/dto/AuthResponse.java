package com.big4.dsatracker.dto;

// Returned after a successful login or registration.
public record AuthResponse(String token, String tokenType, long expiresInMs, String username) {
}
