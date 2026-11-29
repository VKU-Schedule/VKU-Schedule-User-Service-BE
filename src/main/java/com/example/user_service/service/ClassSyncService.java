package com.example.user_service.service;

import com.example.user_service.entity.Schedule;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Pushes the imported timetable to the Scheduling Service, which replaces its MongoDB class
 * collection ({@code university_db.ly_courses}) so students are scheduled from the new import.
 *
 * Endpoint: POST {scheduler.service.url}/internal/classes/import with {"classes": [Schedule...]}.
 * The Scheduling Service maps the Schedule field names (courseName, classNumber, dayOfWeek, ...)
 * to its own Mongo fields. If {@code scheduler.service.url} is empty the sync is skipped.
 */
@Slf4j
@Service
public class ClassSyncService {

    static final String IMPORT_PATH = "/internal/classes/import";

    private final RestTemplate restTemplate;
    private final String schedulerUrl;

    public ClassSyncService(RestTemplateBuilder builder,
                            @Value("${scheduler.service.url:}") String schedulerUrl) {
        // Computing embeddings for ~2000 classes on CPU can take a while
        this.restTemplate = builder
            .connectTimeout(Duration.ofSeconds(10))
            .readTimeout(Duration.ofSeconds(180))
            .build();
        this.schedulerUrl = schedulerUrl == null ? "" : schedulerUrl.replaceAll("/+$", "");
    }

    public boolean isEnabled() {
        return !schedulerUrl.isBlank();
    }

    /**
     * @return number of classes the Scheduling Service stored, or -1 when the sync is disabled
     * @throws IllegalStateException when the Scheduling Service did not confirm the import
     */
    public int sync(List<Schedule> schedules) {
        if (!isEnabled()) {
            log.warn("scheduler.service.url is not set: Scheduling Service classes were NOT updated");
            return -1;
        }
        RequestEntity<Map<String, Object>> request = RequestEntity
            .post(URI.create(schedulerUrl + IMPORT_PATH))
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("classes", schedules));
        Map<?, ?> body = restTemplate.exchange(request, Map.class).getBody();
        Object imported = body == null ? null : body.get("imported");
        if (!(imported instanceof Number number) || number.intValue() != schedules.size()) {
            throw new IllegalStateException("Scheduling Service did not confirm the class import: " + body);
        }
        log.info("Synced {} classes to the Scheduling Service ({})", number.intValue(), body.get("collection"));
        return number.intValue();
    }
}
