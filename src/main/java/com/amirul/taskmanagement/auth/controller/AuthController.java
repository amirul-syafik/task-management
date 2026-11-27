package com.amirul.taskmanagement.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.amirul.taskmanagement.auth.dto.LoginRequest;
import com.amirul.taskmanagement.auth.dto.TokenResponse;
import com.amirul.taskmanagement.auth.dto.ChangePasswordRequest;
import com.amirul.taskmanagement.auth.service.AuthenticationService;
import com.amirul.taskmanagement.auth.service.PasswordChangeService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthenticationService authenticationService;
	private final PasswordChangeService passwordChangeService;

	public AuthController(AuthenticationService authenticationService, PasswordChangeService passwordChangeService) {
		this.authenticationService = authenticationService;
		this.passwordChangeService = passwordChangeService;
	}

	@PostMapping("/login")
	public TokenResponse login(@Valid @RequestBody LoginRequest request) {
		return authenticationService.login(request);
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt) {
		authenticationService.logout(jwt);
		return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
	}

	@PostMapping("/change-password")
	public ResponseEntity<Void> changePassword(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody ChangePasswordRequest request) {
		passwordChangeService.changeOwnPassword(java.util.UUID.fromString(jwt.getSubject()), request);
		return ResponseEntity.noContent().build();
	}
}
