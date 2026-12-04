package com.example.user_service.search;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Client tối giản cho HTTP API của Meilisearch (không dùng SDK), chỉ làm việc với một index.
 * Cấu hình: {@code MEILI_URL} (mặc định http://localhost:7700), {@code MEILI_MASTER_KEY}
 * (gửi dạng {@code Authorization: Bearer <key>}; để trống khi Meilisearch chạy không có key).
 */
@Component
public class MeilisearchClient {

    public static final String INDEX = "courses";
    public static final String PRIMARY_KEY = "id";

    private final RestClient http;
    private final Duration taskTimeout;
    private final Duration taskPollInterval;

    @Autowired
    public MeilisearchClient(RestClient.Builder builder,
                             @Value("${meili.url:http://localhost:7700}") String url,
                             @Value("${meili.master-key:}") String masterKey) {
        this(builder, url, masterKey, Duration.ofSeconds(60), Duration.ofMillis(50));
    }

    public MeilisearchClient(RestClient.Builder builder, String url, String masterKey,
                             Duration taskTimeout, Duration taskPollInterval) {
        RestClient.Builder b = builder.baseUrl(url)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        if (masterKey != null && !masterKey.isBlank()) {
            b = b.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + masterKey);
        }
        this.http = b.build();
        this.taskTimeout = taskTimeout;
        this.taskPollInterval = taskPollInterval;
    }

    // ---------- Index & settings ----------

    /** true nếu index đã có, false nếu Meilisearch trả 404. */
    public boolean indexExists() {
        try {
            http.get().uri("/indexes/{uid}", INDEX).retrieve().toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound e) {
            return false;
        }
    }

    public TaskInfo createIndex() {
        return http.post().uri("/indexes")
                .body(Map.of("uid", INDEX, "primaryKey", PRIMARY_KEY))
                .retrieve().body(TaskInfo.class);
    }

    public TaskInfo updateSearchableAttributes(List<String> attributes) {
        return http.put().uri("/indexes/{uid}/settings/searchable-attributes", INDEX)
                .body(attributes)
                .retrieve().body(TaskInfo.class);
    }

    // ---------- Documents ----------

    /** Thêm hoặc thay (upsert theo {@code id}). Trả task; người gọi tự chờ nếu cần. */
    public TaskInfo addDocuments(List<CourseDocument> documents) {
        return http.post().uri("/indexes/{uid}/documents?primaryKey={pk}", INDEX, PRIMARY_KEY)
                .body(documents)
                .retrieve().body(TaskInfo.class);
    }

    public TaskInfo deleteAllDocuments() {
        return http.delete().uri("/indexes/{uid}/documents", INDEX)
                .retrieve().body(TaskInfo.class);
    }

    /**
     * Tìm kiếm. {@code attributesToSearchOn} = null thì tìm trên mọi searchableAttributes.
     * Index chưa tồn tại (chưa import gì) thì trả rỗng.
     */
    public List<CourseDocument> search(String query, List<String> attributesToSearchOn, int limit) {
        try {
            SearchResponse res = http.post().uri("/indexes/{uid}/search", INDEX)
                    .body(new SearchRequest(query, limit, attributesToSearchOn))
                    .retrieve().body(SearchResponse.class);
            return res == null || res.hits() == null ? List.of() : res.hits();
        } catch (HttpClientErrorException.NotFound e) {
            return List.of();
        }
    }

    // ---------- Tasks ----------

    public Task getTask(long taskUid) {
        return http.get().uri("/tasks/{uid}", taskUid).retrieve().body(Task.class);
    }

    /** Chờ task xong; trả task cuối (succeeded hoặc failed). Quá {@code taskTimeout} thì ném lỗi. */
    public Task waitForTask(long taskUid) {
        long deadline = System.nanoTime() + taskTimeout.toNanos();
        while (true) {
            Task task = getTask(taskUid);
            if (task != null && task.isFinished()) {
                return task;
            }
            if (System.nanoTime() > deadline) {
                throw new MeilisearchException("Meilisearch task " + taskUid + " chưa xong sau " + taskTimeout);
            }
            try {
                Thread.sleep(taskPollInterval.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new MeilisearchException("Bị ngắt khi chờ task " + taskUid, e);
            }
        }
    }

    /** Chờ task và ném lỗi nếu task thất bại. */
    public Task waitForSuccess(TaskInfo info) {
        if (info == null) {
            throw new MeilisearchException("Meilisearch không trả taskUid");
        }
        Task task = waitForTask(info.taskUid());
        if (!task.isSucceeded()) {
            throw new MeilisearchException("Meilisearch task " + task.uid() + " " + task.status() + ": " + task.error());
        }
        return task;
    }

    // ---------- DTOs ----------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TaskInfo(long taskUid, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Task(long uid, String status, Map<String, Object> error) {
        public boolean isFinished() {
            return "succeeded".equals(status) || "failed".equals(status) || "canceled".equals(status);
        }

        public boolean isSucceeded() {
            return "succeeded".equals(status);
        }

        public String errorCode() {
            return error == null ? null : (String) error.get("code");
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SearchRequest(String q, int limit, List<String> attributesToSearchOn) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(List<CourseDocument> hits) {
    }
}
