package com.example.user_service.search;

/** Lỗi khi gọi Meilisearch (HTTP lỗi, task thất bại hoặc quá thời gian chờ). */
public class MeilisearchException extends RuntimeException {

    public MeilisearchException(String message) {
        super(message);
    }

    public MeilisearchException(String message, Throwable cause) {
        super(message, cause);
    }
}
