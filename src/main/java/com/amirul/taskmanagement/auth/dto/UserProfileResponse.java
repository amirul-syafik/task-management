package com.amirul.taskmanagement.auth.dto;

import java.util.UUID;

import com.amirul.taskmanagement.user.UserRole;

public record UserProfileResponse(UUID id, String username, UserRole role, boolean passwordChangeRequired) {
}
