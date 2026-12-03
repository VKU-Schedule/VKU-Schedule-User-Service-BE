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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CourseImportServiceTest {

    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private SemesterRepository semesterRepository;
    @Mock private CohortRepository cohortRepository;
    @Mock private ClassRepository classRepository;
    @Mock private CourseRepository courseRepository;
    @Mock private RestTemplate restTemplate;
    private CourseImportService service;

    @BeforeEach
    void setUp() {
        service = new CourseImportService(new CourseCatalogExcelParser(), academicYearRepository,
            semesterRepository, cohortRepository, classRepository, courseRepository, restTemplate);
        ReflectionTestUtils.setField(service, "searchServiceUrl", "http://search");
        when(academicYearRepository.findByYearName(anyString())).thenReturn(Optional.empty());
        when(academicYearRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(semesterRepository.findBySemesterNameAndAcademicYear(anyString(), any())).thenReturn(Optional.empty());
        when(semesterRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(cohortRepository.findByCohortCodeAndSemester(anyString(), any())).thenReturn(Optional.empty());
        when(cohortRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(classRepository.findByClassCodeAndCohort(anyString(), any())).thenReturn(Optional.empty());
        when(classRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void importsTheParsedCatalog() throws Exception {
        MockMultipartFile file;
        try (InputStream in = getClass().getResourceAsStream("/import/catalog_hk1_26-27.xlsx")) {
            file = new MockMultipartFile("file", "catalog.xlsx", "application/octet-stream", in);
        }

        assertThat(service.importCourses(file)).isEqualTo(1039);

        verify(courseRepository).deleteAll();
        verify(restTemplate).delete("http://search/api/courses/clear");
        verify(restTemplate, times(1039)).postForEntity(eq("http://search/api/courses/index"), any(Map.class), eq(String.class));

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
    }
}
