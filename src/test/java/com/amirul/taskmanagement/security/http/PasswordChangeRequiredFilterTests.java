package com.amirul.taskmanagement.security.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

import jakarta.servlet.FilterChain;
import tools.jackson.databind.ObjectMapper;

class PasswordChangeRequiredFilterTests {
	private final UserRepository userRepository = mock(UserRepository.class);
	private final PasswordChangeRequiredFilter filter = new PasswordChangeRequiredFilter(userRepository, new ObjectMapper());

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void blocksBusinessApiFromTemporaryAccountWithStableProblemCode() throws Exception {
		UUID userId = UUID.randomUUID();
		SecurityContextHolder.getContext().setAuthentication(authentication(userId));
		when(userRepository.findById(userId)).thenReturn(Optional.of(new User("member", "hash", UserRole.USER, true)));
		AtomicInteger downstream = new AtomicInteger();
		MockHttpServletResponse response = invoke("GET", "/api/v1/tasks", downstream);

		assertThat(response.getStatus()).isEqualTo(403);
		assertThat(response.getContentType()).startsWith("application/problem+json");
		assertThat(response.getContentAsString()).contains("PASSWORD_CHANGE_REQUIRED", "Change your password");
		assertThat(downstream.get()).isZero();
	}

	@Test
	void allowsBusinessApiAfterPersistedRequirementIsCleared() throws Exception {
		UUID userId = UUID.randomUUID();
		SecurityContextHolder.getContext().setAuthentication(authentication(userId));
		when(userRepository.findById(userId)).thenReturn(Optional.of(new User("member", "hash", UserRole.USER, false)));
		AtomicInteger downstream = new AtomicInteger();

		assertThat(invoke("GET", "/api/v1/tasks", downstream).getStatus()).isEqualTo(200);
		assertThat(downstream.get()).isEqualTo(1);
	}

	@Test
	void profilePasswordChangeLogoutAndLoginRemainAvailableToTemporaryAccounts() throws Exception {
		UUID userId = UUID.randomUUID();
		SecurityContextHolder.getContext().setAuthentication(authentication(userId));
		AtomicInteger downstream = new AtomicInteger();
		for (String[] endpoint : new String[][] {
				{"GET", "/api/v1/users/me"},
				{"POST", "/api/v1/auth/change-password"},
				{"POST", "/api/v1/auth/logout"},
				{"POST", "/api/v1/auth/login"}}) {
			assertThat(invoke(endpoint[0], endpoint[1], downstream).getStatus()).isEqualTo(200);
		}
		verify(userRepository, never()).findById(userId);
		assertThat(downstream.get()).isEqualTo(4);
	}

	@ParameterizedTest
	@EnumSource(UserRole.class)
	void temporaryAdminAndUserCannotBypassRestrictionThroughAnyBusinessEndpoint(UserRole role) throws Exception {
		UUID userId = UUID.randomUUID();
		SecurityContextHolder.getContext().setAuthentication(authentication(userId, role));
		when(userRepository.findById(userId)).thenReturn(Optional.of(new User("member", "hash", role, true)));
		AtomicInteger downstream = new AtomicInteger();
		String[][] endpoints = {
				{"GET", "/api/v1/tasks"}, {"POST", "/api/v1/tasks"},
				{"GET", "/api/v1/tasks/00000000-0000-0000-0000-000000000000"},
				{"PUT", "/api/v1/tasks/00000000-0000-0000-0000-000000000000"},
				{"PATCH", "/api/v1/tasks/00000000-0000-0000-0000-000000000000/assignee"},
				{"PATCH", "/api/v1/tasks/00000000-0000-0000-0000-000000000000/status"},
				{"DELETE", "/api/v1/tasks/00000000-0000-0000-0000-000000000000"},
				{"GET", "/api/v1/users"}, {"POST", "/api/v1/users"},
				{"GET", "/api/v1/users/assignable"}, {"GET", "/api/v1/auth/unknown"}
		};

		for (String[] endpoint : endpoints) {
			MockHttpServletResponse response = invoke(endpoint[0], endpoint[1], downstream);
			assertThat(response.getStatus()).as("%s %s for %s", endpoint[0], endpoint[1], role).isEqualTo(403);
			assertThat(response.getContentAsString()).contains("PASSWORD_CHANGE_REQUIRED");
		}
		assertThat(downstream.get()).isZero();
	}

	@Test
	void allowsOnlyTheExactMethodAndPathForPasswordChangeExemptions() throws Exception {
		UUID userId = UUID.randomUUID();
		SecurityContextHolder.getContext().setAuthentication(authentication(userId));
		when(userRepository.findById(userId)).thenReturn(Optional.of(new User("member", "hash", UserRole.USER, true)));
		AtomicInteger downstream = new AtomicInteger();

		for (String[] endpoint : new String[][] {
				{"GET", "/api/v1/auth/logout"}, {"POST", "/api/v1/users/me"},
				{"PATCH", "/api/v1/auth/change-password"}, {"GET", "/api/v1/users/assignable"},
				{"GET", "/api/v1/auth/login"}}) {
			assertThat(invoke(endpoint[0], endpoint[1], downstream).getStatus()).isEqualTo(403);
		}
		assertThat(downstream.get()).isZero();
	}

	private MockHttpServletResponse invoke(String method, String path, AtomicInteger downstream) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setMethod(method);
		request.setServletPath(path);
		MockHttpServletResponse response = new MockHttpServletResponse();
		FilterChain chain = (servletRequest, servletResponse) -> {
			downstream.incrementAndGet();
			((MockHttpServletResponse) servletResponse).setStatus(200);
		};
		filter.doFilter(request, response, chain);
		return response;
	}

	private JwtAuthenticationToken authentication(UUID userId) {
		return authentication(userId, UserRole.USER);
	}

	private JwtAuthenticationToken authentication(UUID userId, UserRole role) {
		var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("token")
				.header("alg", "RS256").subject(userId.toString()).claim("role", role.name())
				.issuedAt(java.time.Instant.now()).expiresAt(java.time.Instant.now().plusSeconds(60)).build();
		return new JwtAuthenticationToken(jwt, List.of());
	}
}
