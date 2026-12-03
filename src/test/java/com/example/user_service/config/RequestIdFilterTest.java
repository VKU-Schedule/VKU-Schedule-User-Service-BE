package com.example.user_service.config;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    private String seenRequestId(MockHttpServletRequest request) throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(MDC.get(RequestIdFilter.MDC_KEY)));
        return seen.get();
    }

    @Test
    void putsGatewayRequestIdInMdcAndClearsIt() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/student/academic-years");
        request.addHeader(RequestIdFilter.HEADER, "abc-123");

        assertThat(seenRequestId(request)).isEqualTo("abc-123");
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void generatesIdWhenMissingOrUnsafe() throws Exception {
        assertThat(seenRequestId(new MockHttpServletRequest("GET", "/x"))).hasSize(36);

        MockHttpServletRequest unsafe = new MockHttpServletRequest("GET", "/x");
        unsafe.addHeader(RequestIdFilter.HEADER, "bad\nid");
        assertThat(seenRequestId(unsafe)).isNotEqualTo("bad\nid").hasSize(36);
    }
}
