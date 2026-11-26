package com.amirul.taskmanagement.auth.controller;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.amirul.taskmanagement.auth.dto.UserProfileResponse;
import com.amirul.taskmanagement.auth.service.AuthenticationService;

@RestController
@RequestMapping("/api/v1/users")
public class CurrentUserController {

	private final AuthenticationService authenticationService;

	public CurrentUserController(AuthenticationService authenticationService) {
		this.authenticationService = authenticationService;
	}

	@GetMapping("/me")
	public UserProfileResponse currentUser(@AuthenticationPrincipal Jwt jwt) {
		return authenticationService.currentUser(UUID.fromString(jwt.getSubject()));
	}
}
