package com.amirul.taskmanagement.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.amirul.taskmanagement.auth.controller.AuthController;
import com.amirul.taskmanagement.security.AuthenticatedUser;
import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.security.jwt.JwtTokenService;
import com.amirul.taskmanagement.user.UserRepository;

class AuthenticationEndpointFailureTests {

	private static final String KNOWN_USERNAME = "known-user";
	private static final String CORRECT_PASSWORD = "correct-password";
	private static final String SENSITIVE_PASSWORD = "sensitive-incorrect-password";

	@Test
	void unknownUsernameAndIncorrectPasswordReturnTheSameGenericUnauthorizedResponse() throws Exception {
		PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(username -> {
			if (!KNOWN_USERNAME.equals(username)) {
				throw new UsernameNotFoundException("sensitive username lookup detail");
			}
			return new AuthenticatedUser(UUID.randomUUID(), username, passwordEncoder.encode(CORRECT_PASSWORD), "USER");
		});
		provider.setPasswordEncoder(passwordEncoder);
		MockMvc mockMvc = mvc(new ProviderManager(provider));

		String unknownUsernameResponse = login(mockMvc, "missing-sensitive-user", SENSITIVE_PASSWORD);
		String incorrectPasswordResponse = login(mockMvc, KNOWN_USERNAME, SENSITIVE_PASSWORD);

		assertThat(unknownUsernameResponse).isEqualTo(incorrectPasswordResponse);
		assertThat(unknownUsernameResponse)
				.contains("Invalid username or password")
				.doesNotContain("missing-sensitive-user", KNOWN_USERNAME, SENSITIVE_PASSWORD,
						"sensitive username lookup detail", "passwordHash");
	}

	@Test
	void operationalAuthenticationFailureReturnsGenericServerErrorNotCredentialUnauthorized() throws Exception {
		AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
		when(authenticationManager.authenticate(any())).thenThrow(
				new InternalAuthenticationServiceException("sensitive database connection detail"));
		MockMvc mockMvc = mvc(authenticationManager);

		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"sensitive-user\",\"password\":\"sensitive-password\"}"))
			.andExpect(status().isInternalServerError())
			.andReturn();

		String response = result.getResponse().getContentAsString();
		assertThat(response)
				.contains("The request could not be completed")
				.doesNotContain("Invalid username or password", "sensitive database connection detail",
						"sensitive-user", "sensitive-password", "InternalAuthenticationServiceException");
	}

	private String login(MockMvc mockMvc, String username, String password) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
			.andExpect(status().isUnauthorized())
			.andReturn();
		return result.getResponse().getContentAsString();
	}

	private MockMvc mvc(AuthenticationManager authenticationManager) {
		AuthenticationService authenticationService = new AuthenticationService(authenticationManager,
				mock(JwtTokenService.class), mock(UserRepository.class), mock(RevokedTokenRepository.class), Clock.systemUTC());
		return MockMvcBuilders.standaloneSetup(new AuthController(authenticationService, mock(PasswordChangeService.class)))
				.setControllerAdvice(new ApiExceptionHandler())
				.build();
	}
}
