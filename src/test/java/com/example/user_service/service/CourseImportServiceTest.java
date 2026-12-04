package com.example.user_service.service;

import com.example.user_service.entity.AcademicYear;
import com.example.user_service.entity.ClassEntity;
import com.example.user_service.entity.Cohort;
import com.example.user_service.entity.Course;
import com.example.user_service.entity.Semester;
import com.example.user_service.importer.CourseCatalogExcelParser;
import com.example.user_service.repository.AcademicYearRepository;
import com.example.user_service.repository.ClassRepository;
import com.example.user_service.repository.CohortRepository;
import com.example.user_service.repository.CourseRepository;
import com.example.user_service.repository.SemesterRepository;
import com.example.user_service.search.CourseSearchService;
import com.example.user_service.search.MeilisearchException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CourseImportServiceTest {

    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private SemesterRepository semesterRepository;
    @Mock private CohortRepository cohortRepository;
    @Mock private ClassRepository classRepository;
    @Mock private CourseRepository courseRepository;
    @Mock private CourseSearchService courseSearchService;
    private CourseImportService service;

    @BeforeEach
    void setUp() {
        service = new CourseImportService(new CourseCatalogExcelParser(), academicYearRepository,
            semesterRepository, cohortRepository, classRepository, courseRepository, courseSearchService);
        when(academicYearRepository.findByYearName(anyString())).thenReturn(Optional.empty());
        when(academicYearRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(semesterRepository.findBySemesterNameAndAcademicYear(anyString(), any())).thenReturn(Optional.empty());
        when(semesterRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(cohortRepository.findByCohortCodeAndSemester(anyString(), any())).thenReturn(Optional.empty());
        when(cohortRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(classRepository.findByClassCodeAndCohort(anyString(), any())).thenReturn(Optional.empty());
        when(classRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private MockMultipartFile catalogFile() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/import/catalog_hk1_26-27.xlsx")) {
            return new MockMultipartFile("file", "catalog.xlsx", "application/octet-stream", in);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void importsTheParsedCatalog() throws Exception {
        assertThat(service.importCourses(catalogFile())).isEqualTo(1039);

        verify(courseRepository).deleteAll();
        // Không có transaction trong unit test → index lại ngay, một lần, với đúng các môn đã lưu
        ArgumentCaptor<java.util.Collection<Course>> indexed = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(courseSearchService).replaceAll(indexed.capture());
        assertThat(indexed.getValue()).hasSize(1039);

        ArgumentCaptor<AcademicYear> year = ArgumentCaptor.forClass(AcademicYear.class);
        verify(academicYearRepository).save(year.capture());
        assertThat(year.getValue().getYearName()).isEqualTo("2026-2027");
        ArgumentCaptor<Semester> semester = ArgumentCaptor.forClass(Semester.class);
        verify(semesterRepository).save(semester.capture());
        assertThat(semester.getValue().getSemesterName()).isEqualTo("semester_1");
        ArgumentCaptor<Cohort> cohorts = ArgumentCaptor.forClass(Cohort.class);
        verify(cohortRepository, times(5)).save(cohorts.capture());
        assertThat(cohorts.getAllValues()).extracting(Cohort::getCohortCode).containsExactly("22", "23", "24", "25", "26");
        verify(classRepository, times(130)).save(any(ClassEntity.class));

        ArgumentCaptor<Course> courses = ArgumentCaptor.forClass(Course.class);
        verify(courseRepository, times(1039)).save(courses.capture());
        List<Course> saved = courses.getAllValues();
        assertThat(saved).allSatisfy(c -> {
            assertThat(c.getCourseName()).isNotBlank();
            assertThat(c.getClassEntity()).isNotNull();
            assertThat(c.getTotalCredits()).isNotNull();
            // no "null" / blank subtopics: missing → NULL
            if (c.getSubtopic() != null) {
                assertThat(c.getSubtopic()).isNotBlank().isNotEqualTo("null").isEqualTo(c.getSubtopic().trim());
            }
        });
        assertThat(saved).anyMatch(c -> c.getSubtopic() == null);
        assertThat(saved).anyMatch(c -> c.getSubtopic() != null);
        assertThat(indexed.getValue()).containsExactlyElementsOf(saved);
    }

    @Test
    void meilisearchFailureDoesNotFailTheImport() throws Exception {
        when(courseSearchService.replaceAll(any())).thenThrow(new MeilisearchException("down"));

        assertThat(service.importCourses(catalogFile())).isEqualTo(1039);

        verify(courseRepository, times(1039)).save(any(Course.class));
    }
}
