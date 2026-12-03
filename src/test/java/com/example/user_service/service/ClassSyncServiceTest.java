package com.example.user_service.service;

import com.example.user_service.config.RequestIdConfig;
import com.example.user_service.config.RequestIdFilter;
import com.example.user_service.entity.Schedule;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@RestClientTest(value = ClassSyncService.class, properties = "scheduler.service.url=http://scheduler:8001/")
@Import(RequestIdConfig.class)
class ClassSyncServiceTest {

    @Autowired
    private ClassSyncService classSyncService;

    @Autowired
    private MockRestServiceServer server;

    private static Schedule schedule() {
        Schedule s = new Schedule();
        s.setId(7L);
        s.setCourseName("Lập trình Java");
        s.setClassNumber(2);
        s.setLanguage("Tiếng Việt");
        s.setMajor("");
        s.setClassGroup("GBA, BA");
        s.setSubtopic("");
        s.setInstructor("ThS.Nguyễn Văn A");
        s.setDayOfWeek("Thứ Ba");
        s.setPeriods("[1, 2, 3]");
        s.setLocation("K");
        s.setRoomNumber("A107");
        s.setWeeks("4->18");
        s.setCapacity(60);
        return s;
    }

    @Test
    void postsScheduleRowsToSchedulerImportEndpoint() {
        server.expect(requestTo("http://scheduler:8001/internal/classes/import"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.classes.length()").value(1))
            .andExpect(jsonPath("$.classes[0].courseName").value("Lập trình Java"))
            .andExpect(jsonPath("$.classes[0].classNumber").value(2))
            .andExpect(jsonPath("$.classes[0].dayOfWeek").value("Thứ Ba"))
            .andExpect(jsonPath("$.classes[0].periods").value("[1, 2, 3]"))
            .andExpect(jsonPath("$.classes[0].capacity").value(60))
            .andRespond(withSuccess("{\"imported\": 1, \"collection\": \"ly_courses\"}", MediaType.APPLICATION_JSON));

        assertThat(classSyncService.sync(List.of(schedule()))).isEqualTo(1);
        server.verify();
    }

    @Test
    void forwardsGatewayRequestId() {
        server.expect(requestTo("http://scheduler:8001/internal/classes/import"))
            .andExpect(header(RequestIdFilter.HEADER, "abc-123"))
            .andRespond(withSuccess("{\"imported\": 1}", MediaType.APPLICATION_JSON));

        MDC.put(RequestIdFilter.MDC_KEY, "abc-123");
        try {
            classSyncService.sync(List.of(schedule()));
        } finally {
            MDC.remove(RequestIdFilter.MDC_KEY);
        }
        server.verify();
    }

    @Test
    void failsWhenSchedulerErrors() {
        server.expect(requestTo("http://scheduler:8001/internal/classes/import")).andRespond(withServerError());
        assertThatThrownBy(() -> classSyncService.sync(List.of(schedule()))).isInstanceOf(RuntimeException.class);
    }

    @Test
    void failsWhenSchedulerStoresADifferentCount() {
        server.expect(requestTo("http://scheduler:8001/internal/classes/import"))
            .andRespond(withSuccess("{\"imported\": 0}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> classSyncService.sync(List.of(schedule())))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void skipsWhenUrlIsEmpty() {
        ClassSyncService disabled = new ClassSyncService(new RestTemplateBuilder(), "");
        assertThat(disabled.isEnabled()).isFalse();
        assertThat(disabled.sync(List.of(schedule()))).isEqualTo(-1);
    }
}
