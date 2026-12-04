package com.example.user_service.search;

import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/** Tạo {@link MeilisearchClient} gắn với {@link MockRestServiceServer}. */
public final class MeiliTestSupport {

    public static final String URL = "http://meili.test";
    public static final String KEY = "test-master-key";

    public final MockRestServiceServer server;
    public final MeilisearchClient client;

    public MeiliTestSupport() {
        RestClient.Builder builder = RestClient.builder();
        this.server = MockRestServiceServer.bindTo(builder).build();
        this.client = new MeilisearchClient(builder, URL, KEY, Duration.ofSeconds(2), Duration.ZERO);
    }
}
