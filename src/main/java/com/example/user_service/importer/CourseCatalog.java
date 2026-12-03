package com.example.user_service.importer;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * Parsed course catalog, same shape as the JSON the old Python {@code process_course.py} wrote:
 * {@code academic_year} and {@code semesters: {semester_N: {cohort: {class: [course, ...]}}}}.
 * Maps keep the order in which semesters, cohorts and classes first appear in the file.
 */
public record CourseCatalog(
    @JsonProperty("academic_year") String academicYear,
    @JsonProperty("semesters") Map<String, Map<String, Map<String, List<Entry>>>> semesters) {

    /** One course of a class. {@code subtopic} is null when the file gives none. */
    public record Entry(
        @JsonProperty("course_name") String courseName,
        @JsonProperty("theory_credits") double theoryCredits,
        @JsonProperty("practical_credits") double practicalCredits,
        @JsonProperty("total_credits") double totalCredits,
        @JsonProperty("subtopic") String subtopic) {
    }
}
