package com.example.user_service.controller;

import com.example.user_service.config.SecurityConfig;
import com.example.user_service.repository.*;
import com.example.user_service.security.CurrentUser;
import com.example.user_service.service.ReviewTargetService;
import com.example.user_service.service.UserScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Lịch đã lưu chỉ thuộc về sinh viên trong X-User-Id (gateway gắn từ JWT), không theo userId client gửi. */
@WebMvcTest(StudentController.class)
@Import({SecurityConfig.class, ReviewTargetService.class})
class StudentControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean private UserScheduleService userScheduleService;
    @MockitoBean private AcademicYearRepository academicYearRepository;
    @MockitoBean private SemesterRepository semesterRepository;
    @MockitoBean private CohortRepository cohortRepository;
    @MockitoBean private ClassRepository classRepository;
    @MockitoBean private CourseRepository courseRepository;
    @MockitoBean private ScheduleRepository scheduleRepository;
    @MockitoBean private AdminRepository adminRepository;

    @Test
    void mySchedulesUsesIdentityFromGatewayNotQueryParam() throws Exception {
        when(userScheduleService.getUserSchedules(7L, null)).thenReturn(List.of());

        mvc.perform(get("/api/student/schedules/my-schedules").param("userId", "99")
                        .header(CurrentUser.USER_ID_HEADER, "7").header(CurrentUser.ROLE_HEADER, "STUDENT"))
                .andExpect(status().isOk());

        verify(userScheduleService).getUserSchedules(7L, null);
        verify(userScheduleService, never()).getUserSchedules(eq(99L), any());
    }

    @Test
    void scheduleEndpointsNeedStudentIdentity() throws Exception {
        mvc.perform(get("/api/student/schedules/my-schedules"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/student/schedules/5")
                        .header(CurrentUser.USER_ID_HEADER, "1").header(CurrentUser.ROLE_HEADER, "ADMIN"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userScheduleService);
    }

    @Test
    void cannotDeleteOrUpdateAnotherStudentsSchedule() throws Exception {
        when(userScheduleService.deleteSchedule(7L, 5L)).thenReturn(false);
        when(userScheduleService.updateSchedule(eq(7L), eq(5L), any())).thenReturn(Optional.empty());

        mvc.perform(delete("/api/student/schedules/5")
                        .header(CurrentUser.USER_ID_HEADER, "7").header(CurrentUser.ROLE_HEADER, "STUDENT"))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/student/schedules/5").contentType(MediaType.APPLICATION_JSON).content("{\"userId\":5}")
                        .header(CurrentUser.USER_ID_HEADER, "7").header(CurrentUser.ROLE_HEADER, "STUDENT"))
                .andExpect(status().isNotFound());
    }

    @Test
    void saveIgnoresUserIdInBody() throws Exception {
        mvc.perform(post("/api/student/schedules/save").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":99,\"semesterId\":1,\"schedules\":[]}")
                        .header(CurrentUser.USER_ID_HEADER, "7").header(CurrentUser.ROLE_HEADER, "STUDENT"))
                .andExpect(status().isOk());

        verify(userScheduleService).saveSchedule(eq(7L), any());
    }

    @Test
    void reviewTargetsGroupByCourseDropBlankInstructorsAndSort() throws Exception {
        when(scheduleRepository.findDistinctCourseNameAndInstructor()).thenReturn(List.of(
                new Object[]{"Lập trình Java", "Trần Văn B"},
                new Object[]{"Cơ sở dữ liệu", "Nguyễn Văn A"},
                new Object[]{"Lập trình Java", " Nguyễn Thị C "},
                new Object[]{"Lập trình Java", "Nguyễn Thị C"},
                new Object[]{"Lập trình Java", "   "},
                new Object[]{"Anh văn 1", null},
                new Object[]{"  ", "Ai đó"},
                new Object[]{null, "Ai đó"},
                new Object[]{"Đồ án cơ sở", "Lê Văn D"},
                new Object[]{"Cơ sở dữ liệu ", ""}));

        mvc.perform(get("/api/student/review-targets")
                        .header(CurrentUser.USER_ID_HEADER, "7").header(CurrentUser.ROLE_HEADER, "STUDENT"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"courseName": "Anh văn 1", "instructors": []},
                          {"courseName": "Cơ sở dữ liệu", "instructors": ["Nguyễn Văn A"]},
                          {"courseName": "Đồ án cơ sở", "instructors": ["Lê Văn D"]},
                          {"courseName": "Lập trình Java", "instructors": ["Nguyễn Thị C", "Trần Văn B"]}
                        ]""", org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    void reviewTargetsEmptyWhenNoTimetable() throws Exception {
        when(scheduleRepository.findDistinctCourseNameAndInstructor()).thenReturn(List.of());

        mvc.perform(get("/api/student/review-targets"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }
}
