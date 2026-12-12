package com.example.user_service.controller;

import com.example.user_service.dto.SaveScheduleRequest;
import com.example.user_service.entity.*;
import com.example.user_service.repository.*;
import com.example.user_service.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/student")
@RequiredArgsConstructor
public class StudentController {

    private final AcademicYearRepository academicYearRepository;
    private final SemesterRepository semesterRepository;
    private final CohortRepository cohortRepository;
    private final ClassRepository classRepository;
    private final CourseRepository courseRepository;
    private final ScheduleRepository scheduleRepository;
    private final com.example.user_service.service.UserScheduleService userScheduleService;
    private final com.example.user_service.service.ReviewTargetService reviewTargetService;

    @GetMapping("/academic-years")
    public ResponseEntity<List<AcademicYear>> getAcademicYears() {
        return ResponseEntity.ok(academicYearRepository.findAll());
    }

    @GetMapping("/semesters")
    public ResponseEntity<List<Semester>> getSemesters(@RequestParam Long academicYearId) {
        AcademicYear academicYear = academicYearRepository.findById(academicYearId)
            .orElseThrow(() -> new RuntimeException("Academic year not found"));
        return ResponseEntity.ok(semesterRepository.findByAcademicYear(academicYear));
    }

    @GetMapping("/cohorts")
    public ResponseEntity<List<Cohort>> getCohorts(@RequestParam Long semesterId) {
        Semester semester = semesterRepository.findById(semesterId)
            .orElseThrow(() -> new RuntimeException("Semester not found"));
        return ResponseEntity.ok(cohortRepository.findBySemester(semester));
    }

    @GetMapping("/classes")
    public ResponseEntity<List<ClassEntity>> getClasses(@RequestParam Long cohortId) {
        Cohort cohort = cohortRepository.findById(cohortId)
            .orElseThrow(() -> new RuntimeException("Cohort not found"));
        return ResponseEntity.ok(classRepository.findByCohort(cohort));
    }

    @GetMapping("/courses")
    public ResponseEntity<List<Course>> getCourses(@RequestParam Long classId) {
        ClassEntity classEntity = classRepository.findById(classId)
            .orElseThrow(() -> new RuntimeException("Class not found"));
        return ResponseEntity.ok(courseRepository.findByClassEntity(classEntity));
    }

    @GetMapping("/schedules/by-course")
    public ResponseEntity<List<Schedule>> getSchedulesByCourse(
            @RequestParam String courseName,
            @RequestParam(required = false) String subtopic) {
        List<Schedule> schedules;
        
        if (subtopic != null && !subtopic.isEmpty() && !"null".equalsIgnoreCase(subtopic)) {
            // Query for schedules with specific subtopic (not empty)
            schedules = scheduleRepository.findByCourseNameAndSubtopicNotEmpty(courseName, subtopic);
        } else {
            // Query for schedules with empty subtopic
            schedules = scheduleRepository.findByCourseNameAndSubtopicEmpty(courseName);
        }
        
        return ResponseEntity.ok(schedules);
    }

    // Môn học + giảng viên trong thời khoá biểu, để sinh viên chọn khi viết đánh giá
    @GetMapping("/review-targets")
    public ResponseEntity<List<com.example.user_service.dto.ReviewTarget>> getReviewTargets() {
        return ResponseEntity.ok(reviewTargetService.getReviewTargets());
    }

    // Lịch đã lưu luôn thuộc về sinh viên đang đăng nhập (X-User-Id do gateway gắn từ JWT).
    // userId trong body / query (FE cũ còn gửi) bị bỏ qua; lịch của người khác trả 404.

    @PostMapping("/schedules/save")
    public ResponseEntity<?> saveSchedule(
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userIdHeader,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role,
            @RequestBody SaveScheduleRequest request) {
        long userId = CurrentUser.requireStudent(userIdHeader, role);
        try {
            UserSchedule saved = userScheduleService.saveSchedule(userId, request);
            return ResponseEntity.ok(saved);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Failed to save schedule: " + e.getMessage());
        }
    }

    @GetMapping("/schedules/my-schedules")
    public ResponseEntity<List<UserSchedule>> getMySchedules(
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userIdHeader,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role,
            @RequestParam(required = false) Long semesterId) {
        long userId = CurrentUser.requireStudent(userIdHeader, role);
        try {
            List<UserSchedule> schedules = userScheduleService.getUserSchedules(userId, semesterId);
            return ResponseEntity.ok(schedules);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/schedules/{scheduleId}")
    public ResponseEntity<String> deleteSchedule(
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userIdHeader,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role,
            @PathVariable Long scheduleId) {
        long userId = CurrentUser.requireStudent(userIdHeader, role);
        if (!userScheduleService.deleteSchedule(userId, scheduleId)) {
            return ResponseEntity.status(404).body("Schedule not found");
        }
        return ResponseEntity.ok("Schedule deleted successfully");
    }

    @PutMapping("/schedules/{scheduleId}")
    public ResponseEntity<?> updateSchedule(
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userIdHeader,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role,
            @PathVariable Long scheduleId,
            @RequestBody SaveScheduleRequest request) {
        long userId = CurrentUser.requireStudent(userIdHeader, role);
        try {
            return userScheduleService.updateSchedule(userId, scheduleId, request)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.status(404).body("Schedule not found"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Failed to update schedule: " + e.getMessage());
        }
    }
}
