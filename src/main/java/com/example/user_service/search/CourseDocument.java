package com.example.user_service.search;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Một môn học trong index Meilisearch {@code courses}. Cũng là body request/response của API,
 * nên giữ đúng 4 trường {@code id, courseName, subtopic, searchText}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CourseDocument {

    private String id;

    private String courseName;

    private String subtopic;

    /** courseName + subtopic + bản bỏ dấu, để tìm "lap trinh" vẫn ra "Lập trình". */
    private String searchText;
}
