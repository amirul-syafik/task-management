package com.amirul.taskmanagement.security.http;

import java.io.IOException;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.ObjectMapper;
import com.amirul.taskmanagement.user.UserRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Blocks business APIs until the persisted account password-change requirement is cleared. */
public final class PasswordChangeRequiredFilter extends OncePerRequestFilter {
	private static final String REQUIRED_CODE = "PASSWORD_CHANGE_REQUIRED";
	private static final String REQUIRED_DETAIL = "Change your password before accessing this resource.";
	private final UserRepository userRepository;
	private final ObjectMapper objectMapper;

	public PasswordChangeRequiredFilter(UserRepository userRepository, ObjectMapper objectMapper) {
		this.userRepository = userRepository;
		this.objectMapper = objectMapper;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getServletPath();
		return !path.startsWith("/api/") || "OPTIONS".equals(request.getMethod())
				|| ("GET".equals(request.getMethod()) && "/api/v1/users/me".equals(path))
				|| ("POST".equals(request.getMethod()) && ("/api/v1/auth/login".equals(path)
						|| "/api/v1/auth/logout".equals(path)
						|| "/api/v1/auth/change-password".equals(path)));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication) || !authentication.isAuthenticated()) {
			chain.doFilter(request, response);
			return;
		}

		UUID userId;
		try {
			userId = UUID.fromString(jwtAuthentication.getToken().getSubject());
		} catch (IllegalArgumentException exception) {
			writeProblem(response, HttpStatus.UNAUTHORIZED, "Unauthorized", "Authentication is required or invalid.", null);
			return;
		}

		try {
			var account = userRepository.findById(userId);
			if (account.isEmpty()) {
				writeProblem(response, HttpStatus.UNAUTHORIZED, "Unauthorized", "Authentication is required or invalid.", null);
				return;
			}
			if (account.get().isPasswordChangeRequired()) {
				writeProblem(response, HttpStatus.FORBIDDEN, "Forbidden", REQUIRED_DETAIL, REQUIRED_CODE);
				return;
			}
		} catch (DataAccessException exception) {
			writeProblem(response, HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
					"Account access could not be verified.", null);
			return;
		}
		chain.doFilter(request, response);
	}

	private void writeProblem(HttpServletResponse response, HttpStatus status, String title, String detail, String code)
			throws IOException {
		response.setStatus(status.value());
		response.setCharacterEncoding(java.nio.charset.StandardCharsets.UTF_8.name());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		var body = new java.util.LinkedHashMap<String, Object>();
		body.put("type", "about:blank");
		body.put("title", title);
		body.put("status", status.value());
		body.put("detail", detail);
		if (code != null) body.put("code", code);
		objectMapper.writeValue(response.getOutputStream(), body);
	}
}
