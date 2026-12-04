package com.example.user_service.search;

import com.example.user_service.config.SecurityConfig;
import com.example.user_service.repository.AdminRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tìm môn mở cho GET (gateway đã kiểm JWT); các route ghi cũ của Search Service bị chặn. */
@WebMvcTest(CourseSearchController.class)
@Import(SecurityConfig.class)
class CourseSearchControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean private CourseSearchService courseSearchService;
    @MockitoBean private AdminRepository adminRepository;

    @Test
    void searchEndpointsAreOpenForGet() throws Exception {
        when(courseSearchService.searchByText("lap trinh")).thenReturn(List.of(
                new CourseDocument("1", "Lập trình C", "", "Lập trình C Lap trinh C")));
        when(courseSearchService.searchByCourseName("java")).thenReturn(List.of());
        when(courseSearchService.searchBySubtopic("do an")).thenReturn(List.of());

        mvc.perform(get("/api/courses/search").param("query", "lap trinh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("1"))
                .andExpect(jsonPath("$[0].courseName").value("Lập trình C"))
                .andExpect(jsonPath("$[0].subtopic").value(""))
                .andExpect(jsonPath("$[0].searchText").value("Lập trình C Lap trinh C"));
        mvc.perform(get("/api/courses/search/by-name").param("courseName", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mvc.perform(get("/api/courses/search/by-subtopic").param("subtopic", "do an"))
                .andExpect(status().isOk());
    }

    @Test
    void oldWriteRoutesAreBlocked() throws Exception {
        mvc.perform(post("/api/courses/index").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseName\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/courses/clear"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/courses/all"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/courses/search").param("query", "x"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(courseSearchService);
    }
}
