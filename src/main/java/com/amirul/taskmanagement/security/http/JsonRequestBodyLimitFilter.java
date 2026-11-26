package com.amirul.taskmanagement.security.http;

import java.io.ByteArrayInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/** Limits JSON request bodies before authentication and controller dispatch. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class JsonRequestBodyLimitFilter extends OncePerRequestFilter {

	public static final int MAX_BODY_BYTES = 1_048_576;
	private static final int PROBE_BODY_BYTES = MAX_BODY_BYTES + 1;

	private final ObjectMapper objectMapper;

	public JsonRequestBodyLimitFilter(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		if (!isJsonRequest(request)) {
			filterChain.doFilter(request, response);
			return;
		}

		byte[] body = request.getInputStream().readNBytes(PROBE_BODY_BYTES);
		if (body.length > MAX_BODY_BYTES) {
			writePayloadTooLarge(response);
			return;
		}

		filterChain.doFilter(new CachedJsonBodyRequest(request, body), response);
	}

	private boolean isJsonRequest(HttpServletRequest request) {
		String contentType = request.getContentType();
		if (contentType == null) {
			return false;
		}
		String mediaType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
		return mediaType.equals("application/json")
				|| (mediaType.startsWith("application/") && mediaType.endsWith("+json"));
	}

	private void writePayloadTooLarge(HttpServletResponse response) throws IOException {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.PAYLOAD_TOO_LARGE,
				"Request body exceeds the maximum allowed size");
		problem.setTitle(HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase());
		response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
		response.setContentType("application/problem+json");
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		objectMapper.writeValue(response.getOutputStream(), problem);
	}

	private static final class CachedJsonBodyRequest extends HttpServletRequestWrapper {

		private final byte[] body;
		private ServletInputStream inputStream;
		private BufferedReader reader;

		private CachedJsonBodyRequest(HttpServletRequest request, byte[] body) {
			super(request);
			this.body = body;
		}

		@Override
		public int getContentLength() {
			return body.length;
		}

		@Override
		public long getContentLengthLong() {
			return body.length;
		}

		@Override
		public ServletInputStream getInputStream() {
			if (inputStream == null) {
				ByteArrayInputStream source = new ByteArrayInputStream(body);
				inputStream = new ServletInputStream() {
					@Override
				public int read() {
					return source.read();
				}

					@Override
				public boolean isFinished() {
					return source.available() == 0;
					}

					@Override
				public boolean isReady() {
					return true;
					}

					@Override
				public void setReadListener(ReadListener readListener) {
						throw new UnsupportedOperationException("Asynchronous body reads are not supported");
					}
				};
			}
			return inputStream;
		}

		@Override
		public BufferedReader getReader() throws IOException {
			if (reader == null) {
				String encoding = getCharacterEncoding();
				Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
				reader = new BufferedReader(new InputStreamReader(getInputStream(), charset));
			}
			return reader;
		}
	}
}
