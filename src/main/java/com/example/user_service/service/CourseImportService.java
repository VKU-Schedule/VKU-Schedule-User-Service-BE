package com.example.user_service.service;

import com.example.user_service.entity.*;
import com.example.user_service.importer.CourseCatalog;
import com.example.user_service.importer.CourseCatalogExcelParser;
import com.example.user_service.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CourseImportService {

    private final CourseCatalogExcelParser catalogParser;
    private final AcademicYearRepository academicYearRepository;
    private final SemesterRepository semesterRepository;
    private final CohortRepository cohortRepository;
    private final ClassRepository classRepository;
    private final CourseRepository courseRepository;
    private final RestTemplate restTemplate;

    @Value("${search.service.url}")
    private String searchServiceUrl;

    @Transactional
    public int importCourses(MultipartFile file) throws Exception {
        CourseCatalog catalog;
        try (InputStream in = file.getInputStream()) {
            catalog = catalogParser.parse(in);
        }

        // Delete all old data before importing new data
        deleteAllCourseData();

        // Clear Elasticsearch index
        clearElasticsearchIndex();

        String academicYearName = catalog.academicYear();
        AcademicYear academicYear = academicYearRepository.findByYearName(academicYearName)
            .orElseGet(() -> {
                AcademicYear ay = new AcademicYear();
                ay.setYearName(academicYearName);
                return academicYearRepository.save(ay);
            });

        int count = 0;
        for (var semesterEntry : catalog.semesters().entrySet()) {
            String semesterName = semesterEntry.getKey();
            Semester semester = semesterRepository.findBySemesterNameAndAcademicYear(semesterName, academicYear)
                .orElseGet(() -> {
                    Semester s = new Semester();
                    s.setSemesterName(semesterName);
                    s.setAcademicYear(academicYear);
                    return semesterRepository.save(s);
                });

            for (var cohortEntry : semesterEntry.getValue().entrySet()) {
                String cohortCode = cohortEntry.getKey();
                Cohort cohort = cohortRepository.findByCohortCodeAndSemester(cohortCode, semester)
                    .orElseGet(() -> {
                        Cohort c = new Cohort();
                        c.setCohortCode(cohortCode);
                        c.setSemester(semester);
                        return cohortRepository.save(c);
                    });

                for (var classEntry : cohortEntry.getValue().entrySet()) {
                    String classCode = classEntry.getKey();
                    ClassEntity classEntity = classRepository.findByClassCodeAndCohort(classCode, cohort)
                        .orElseGet(() -> {
                            ClassEntity ce = new ClassEntity();
                            ce.setClassCode(classCode);
                            ce.setCohort(cohort);
                            return classRepository.save(ce);
                        });

                    for (CourseCatalog.Entry entry : classEntry.getValue()) {
                        Course course = new Course();
                        course.setCourseName(entry.courseName());
                        // null / blank subtopic → NULL
                        String subtopic = entry.subtopic() == null ? null : entry.subtopic().trim();
                        course.setSubtopic(subtopic == null || subtopic.isEmpty() ? null : subtopic);
                        course.setTheoryCredits(entry.theoryCredits());
                        course.setPracticalCredits(entry.practicalCredits());
                        course.setTotalCredits(entry.totalCredits());
                        course.setClassEntity(classEntity);

                        courseRepository.save(course);

                        // Index to ElasticSearch
                        indexCourseToElasticsearch(course);
                        count++;
                    }
                }
            }
        }

        return count;
    }

    private void deleteAllCourseData() {
        // Delete in reverse order of foreign key dependencies
        courseRepository.deleteAll();
        classRepository.deleteAll();
        cohortRepository.deleteAll();
        semesterRepository.deleteAll();
        academicYearRepository.deleteAll();
    }
    
    private void clearElasticsearchIndex() {
        try {
            String url = searchServiceUrl + "/api/courses/clear";
            restTemplate.delete(url);
        } catch (Exception e) {
            // Log error but don't fail the import
            System.err.println("Failed to clear Elasticsearch index: " + e.getMessage());
        }
    }

    private void indexCourseToElasticsearch(Course course) {
        try {
            String url = searchServiceUrl + "/api/courses/index";
            
            // Create DTO with only courseName and subtopic
            Map<String, String> indexRequest = Map.of(
                "courseName", course.getCourseName() != null ? course.getCourseName() : "",
                "subtopic", course.getSubtopic() != null ? course.getSubtopic() : ""
            );
            
            restTemplate.postForEntity(url, indexRequest, String.class);
        } catch (Exception e) {
            // Log error but don't fail the import
            System.err.println("Failed to index course to Elasticsearch: " + e.getMessage());
        }
    }
}
