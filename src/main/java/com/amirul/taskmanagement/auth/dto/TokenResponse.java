package com.amirul.taskmanagement.auth.dto;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
