package com.amirul.taskmanagement.security.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;

class JsonRequestBodyLimitFilterTests {

	private JsonRequestBodyLimitFilter filter;

	@BeforeEach
	void setUp() {
		filter = new JsonRequestBodyLimitFilter(new ObjectMapper());
	}

	@Test
	void permitsJsonBodyJustBelowLimit() throws Exception {
		assertAccepted(new byte[JsonRequestBodyLimitFilter.MAX_BODY_BYTES - 1], false, false);
	}

	@Test
	void permitsJsonBodyExactlyAtLimit() throws Exception {
		assertAccepted(new byte[JsonRequestBodyLimitFilter.MAX_BODY_BYTES], false, false);
	}

	@Test
	void rejectsBodyAboveLimitWithProblemDetailsBeforeDownstreamController() throws Exception {
		MockHttpServletResponse response = invoke(new byte[JsonRequestBodyLimitFilter.MAX_BODY_BYTES + 1], false, false);

		assertThat(response.getStatus()).isEqualTo(413);
		assertThat(response.getContentType()).startsWith("application/problem+json");
		assertThat(response.getContentAsString()).contains("\"status\":413", "\"title\":\"Payload Too Large\"");
	}

	@Test
	void enforcesLimitWhenContentLengthIsUnavailable() throws Exception {
		MockHttpServletResponse accepted = invoke(new byte[JsonRequestBodyLimitFilter.MAX_BODY_BYTES], true, false);
		MockHttpServletResponse rejected = invoke(new byte[JsonRequestBodyLimitFilter.MAX_BODY_BYTES + 1], true, false);

		assertThat(accepted.getStatus()).isEqualTo(200);
		assertThat(rejected.getStatus()).isEqualTo(413);
	}

	@Test
	void enforcesLimitForChunkedTransferEncoding() throws Exception {
		MockHttpServletResponse response = invoke(new byte[JsonRequestBodyLimitFilter.MAX_BODY_BYTES + 1], true, true);

		assertThat(response.getStatus()).isEqualTo(413);
	}

	private void assertAccepted(byte[] body, boolean withoutContentLength, boolean chunked) throws Exception {
		MockHttpServletResponse response = invoke(body, withoutContentLength, chunked);
		assertThat(response.getStatus()).isEqualTo(200);
	}

	private MockHttpServletResponse invoke(byte[] body, boolean withoutContentLength, boolean chunked) throws Exception {
		MockHttpServletRequest request = withoutContentLength
				? new MockHttpServletRequest() {
					@Override
					public int getContentLength() {
						return -1;
					}

					@Override
					public long getContentLengthLong() {
						return -1;
					}
				}
				: new MockHttpServletRequest();
		request.setMethod("POST");
		request.setContentType("application/json");
		request.setContent(body);
		if (chunked) {
			request.addHeader("Transfer-Encoding", "chunked");
		}
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicInteger downstreamInvocations = new AtomicInteger();
		FilterChain chain = (servletRequest, servletResponse) -> {
			downstreamInvocations.incrementAndGet();
			assertThat(servletRequest.getInputStream().readAllBytes()).hasSize(body.length);
		};

		filter.doFilter(request, response, chain);

		assertThat(downstreamInvocations.get()).isEqualTo(body.length > JsonRequestBodyLimitFilter.MAX_BODY_BYTES ? 0 : 1);
		return response;
	}
}
