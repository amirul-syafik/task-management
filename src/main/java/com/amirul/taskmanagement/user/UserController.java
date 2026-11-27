package com.amirul.taskmanagement.user;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.amirul.taskmanagement.user.dto.UserCreateRequest;
import com.amirul.taskmanagement.user.dto.AssignableUserResponse;
import com.amirul.taskmanagement.user.dto.UserResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {
	private final UserManagementService userManagementService;

	public UserController(UserManagementService userManagementService) {
		this.userManagementService = userManagementService;
	}

	@GetMapping
	public Page<UserResponse> listUsers(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "100") int size) {
		return userManagementService.listUsers(userId(jwt), page, size);
	}

	@GetMapping("/assignable")
	public Page<AssignableUserResponse> listAssignableUsers(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "100") int size) {
		return userManagementService.listAssignableUsers(userId(jwt), page, size);
	}

	@PostMapping
	public ResponseEntity<UserResponse> createUser(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody UserCreateRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(userManagementService.createUser(userId(jwt), request));
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
