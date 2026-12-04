package com.example.user_service.search;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class MeilisearchIndexInitializerTest {

    private static final String BASE = MeiliTestSupport.URL;

    @Test
    void createsMissingIndexAndSetsSearchableAttributes() {
        MeiliTestSupport m = new MeiliTestSupport();
        m.server.expect(once(), requestTo(BASE + "/indexes/courses"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + MeiliTestSupport.KEY))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"index_not_found\"}"));
        m.server.expect(once(), requestTo(BASE + "/indexes"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.uid").value("courses"))
                .andExpect(jsonPath("$.primaryKey").value("id"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":1,\"status\":\"enqueued\"}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/1"))
                .andRespond(withSuccess("{\"uid\":1,\"status\":\"processing\"}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/tasks/1"))
                .andRespond(withSuccess("{\"uid\":1,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/settings/searchable-attributes"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(content().json("[\"courseName\",\"subtopic\",\"searchText\"]", true))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":2,\"status\":\"enqueued\"}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/2"))
                .andRespond(withSuccess("{\"uid\":2,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));

        new MeilisearchIndexInitializer(m.client).initialize();

        m.server.verify();
    }

    @Test
    void existingIndexOnlyUpdatesSettings() {
        MeiliTestSupport m = new MeiliTestSupport();
        m.server.expect(once(), requestTo(BASE + "/indexes/courses"))
                .andRespond(withSuccess("{\"uid\":\"courses\",\"primaryKey\":\"id\"}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/settings/searchable-attributes"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":5}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/5"))
                .andRespond(withSuccess("{\"uid\":5,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));

        new MeilisearchIndexInitializer(m.client).initialize();

        m.server.verify();
    }

    @Test
    void retriesWhileMeilisearchIsDownThenSucceeds() {
        MeiliTestSupport m = new MeiliTestSupport();
        m.server.expect(once(), requestTo(BASE + "/indexes/courses"))
                .andRespond(withServiceUnavailable());
        m.server.expect(once(), requestTo(BASE + "/indexes/courses"))
                .andRespond(withSuccess("{\"uid\":\"courses\"}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/settings/searchable-attributes"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":3}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/3"))
                .andRespond(withSuccess("{\"uid\":3,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));

        MeilisearchIndexInitializer init = new MeilisearchIndexInitializer(m.client);
        init.setAttempts(3);
        init.setRetryDelayMs(0);

        assertThat(init.initializeWithRetry()).isTrue();
        m.server.verify();
    }

    @Test
    void givesUpWithoutThrowingWhenMeilisearchStaysDown() {
        MeiliTestSupport m = new MeiliTestSupport();
        m.server.expect(org.springframework.test.web.client.ExpectedCount.times(2), requestTo(BASE + "/indexes/courses"))
                .andRespond(withServiceUnavailable());

        MeilisearchIndexInitializer init = new MeilisearchIndexInitializer(m.client);
        init.setAttempts(2);
        init.setRetryDelayMs(0);

        assertThat(init.initializeWithRetry()).isFalse();
        m.server.verify();
    }
}
