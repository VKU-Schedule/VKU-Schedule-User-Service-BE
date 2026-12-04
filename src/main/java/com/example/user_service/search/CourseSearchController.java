package com.example.user_service.search;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Tìm môn học trong Meilisearch (trước đây là Search Service riêng). Chỉ có GET: index được nạp lại
 * trong tiến trình khi admin import danh mục môn ({@link com.example.user_service.service.CourseImportService}).
 */
@RestController
@RequestMapping("/api/courses/search")
@RequiredArgsConstructor
public class CourseSearchController {

    private final CourseSearchService courseSearchService;

    @GetMapping
    public ResponseEntity<List<CourseDocument>> search(@RequestParam String query) {
        return ResponseEntity.ok(courseSearchService.searchByText(query));
    }

    @GetMapping("/by-name")
    public ResponseEntity<List<CourseDocument>> searchByName(@RequestParam String courseName) {
        return ResponseEntity.ok(courseSearchService.searchByCourseName(courseName));
    }

    @GetMapping("/by-subtopic")
    public ResponseEntity<List<CourseDocument>> searchBySubtopic(@RequestParam String subtopic) {
        return ResponseEntity.ok(courseSearchService.searchBySubtopic(subtopic));
    }
}
