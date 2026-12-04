package com.example.user_service.search;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Lúc khởi động: tạo index {@code courses} (primaryKey {@code id}) nếu chưa có và đặt searchableAttributes.
 * Chạy trên thread riêng và thử lại vài lần, nên app vẫn lên khi Meilisearch chưa sẵn sàng.
 * Nếu vẫn không được: index sẽ được Meilisearch tự tạo ở lần index đầu tiên (mọi trường đều tìm được).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "meili.init.enabled", havingValue = "true", matchIfMissing = true)
public class MeilisearchIndexInitializer {

    public static final List<String> SEARCHABLE_ATTRIBUTES = List.of("courseName", "subtopic", "searchText");

    private final MeilisearchClient client;

    @Value("${meili.init.attempts:10}")
    private int attempts = 10;

    @Value("${meili.init.retry-delay-ms:3000}")
    private long retryDelayMs = 3000;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        Thread t = new Thread(this::initializeWithRetry, "meili-init");
        t.setDaemon(true);
        t.start();
    }

    /** @return true nếu đã cấu hình xong index. */
    public boolean initializeWithRetry() {
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                initialize();
                log.info("Meilisearch index '{}' sẵn sàng (searchableAttributes={})",
                        MeilisearchClient.INDEX, SEARCHABLE_ATTRIBUTES);
                return true;
            } catch (Exception e) {
                log.warn("Chưa cấu hình được Meilisearch (lần {}/{}): {}", attempt, attempts, e.getMessage());
                if (attempt < attempts) {
                    try {
                        Thread.sleep(retryDelayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
        }
        log.error("Bỏ cuộc cấu hình Meilisearch index '{}' sau {} lần thử", MeilisearchClient.INDEX, attempts);
        return false;
    }

    public void initialize() {
        if (!client.indexExists()) {
            MeilisearchClient.Task task = client.waitForTask(client.createIndex().taskUid());
            // index_already_exists: một instance khác vừa tạo, coi như xong
            if (!task.isSucceeded() && !"index_already_exists".equals(task.errorCode())) {
                throw new MeilisearchException("Tạo index thất bại: " + task.error());
            }
        }
        client.waitForSuccess(client.updateSearchableAttributes(SEARCHABLE_ATTRIBUTES));
    }

    void setAttempts(int attempts) {
        this.attempts = attempts;
    }

    void setRetryDelayMs(long retryDelayMs) {
        this.retryDelayMs = retryDelayMs;
    }
}
