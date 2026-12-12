package com.example.user_service.service;

import com.example.user_service.entity.*;
import com.example.user_service.importer.CourseCatalog;
import com.example.user_service.importer.CourseCatalogExcelParser;
import com.example.user_service.importer.SemesterNames;
import com.example.user_service.repository.*;
import com.example.user_service.search.CourseSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CourseImportService {

    private final CourseCatalogExcelParser catalogParser;
    private final AcademicYearRepository academicYearRepository;
    private final SemesterRepository semesterRepository;
    private final CohortRepository cohortRepository;
    private final ClassRepository classRepository;
    private final CourseRepository courseRepository;
    private final CourseSearchService courseSearchService;

    @Transactional
    public int importCourses(MultipartFile file) throws Exception {
        CourseCatalog catalog;
        try (InputStream in = file.getInputStream()) {
            catalog = catalogParser.parse(in);
        }

        // Delete all old data before importing new data
        deleteAllCourseData();

        String academicYearName = catalog.academicYear();
        AcademicYear academicYear = academicYearRepository.findByYearName(academicYearName)
            .orElseGet(() -> {
                AcademicYear ay = new AcademicYear();
                ay.setYearName(academicYearName);
                return academicYearRepository.save(ay);
            });

        List<Course> saved = new ArrayList<>();
        for (var semesterEntry : catalog.semesters().entrySet()) {
            String semesterName = SemesterNames.displayName(semesterEntry.getKey());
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
                        saved.add(course);
                    }
                }
            }
        }

        reindexSearchAfterCommit(saved);
        return saved.size();
    }

    /**
     * Nạp lại index Meilisearch sau khi MySQL commit (không giữ transaction mở trong lúc chờ
     * Meilisearch, và rollback thì index cũ vẫn còn). Meilisearch lỗi chỉ ghi log: import vẫn thành công.
     */
    private void reindexSearchAfterCommit(List<Course> courses) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    reindexSearch(courses);
                }
            });
        } else {
            reindexSearch(courses);
        }
    }

    private void reindexSearch(List<Course> courses) {
        try {
            int indexed = courseSearchService.replaceAll(courses);
            log.info("Đã index {} môn vào Meilisearch ({} dòng import)", indexed, courses.size());
        } catch (Exception e) {
            log.warn("Không cập nhật được index tìm kiếm Meilisearch, dữ liệu MySQL vẫn đã import: {}", e.getMessage());
        }
    }

    private void deleteAllCourseData() {
        // Delete in reverse order of foreign key dependencies
        courseRepository.deleteAll();
        classRepository.deleteAll();
        cohortRepository.deleteAll();
        semesterRepository.deleteAll();
        academicYearRepository.deleteAll();
    }
}
