package com.amirul.taskmanagement.user.dto;

import java.util.UUID;

import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRole;

public record UserResponse(UUID id, String username, UserRole role) {
	public static UserResponse from(User user) {
		return new UserResponse(user.getId(), user.getUsername(), user.getRole());
	}
}
