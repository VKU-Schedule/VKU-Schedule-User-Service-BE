package com.example.user_service.search;

import com.example.user_service.entity.Course;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class CourseSearchServiceTest {

    private static final String BASE = MeiliTestSupport.URL;

    private MeiliTestSupport m;
    private CourseSearchService service;

    @BeforeEach
    void setUp() {
        m = new MeiliTestSupport();
        service = new CourseSearchService(m.client);
    }

    private static String expectedId(String name, String subtopic) {
        return UUID.nameUUIDFromBytes((name + "|" + subtopic).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static Course course(String name, String subtopic) {
        Course c = new Course();
        c.setCourseName(name);
        c.setSubtopic(subtopic);
        return c;
    }

    private void expectClear(long taskUid) {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":" + taskUid + "}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/" + taskUid))
                .andRespond(withSuccess("{\"uid\":" + taskUid + ",\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));
    }

    @Test
    void replaceAllClearsThenAddsWithDeterministicIdAndFoldedSearchText() {
        String id = expectedId("Lập trình Java", "Đồ án");
        expectClear(1);
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents?primaryKey=id"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + MeiliTestSupport.KEY))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].courseName").value("Lập trình Java"))
                .andExpect(jsonPath("$[0].subtopic").value("Đồ án"))
                .andExpect(jsonPath("$[0].searchText").value("Lập trình Java Đồ án Lap trinh Java Do an"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":2}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/2"))
                .andRespond(withSuccess("{\"uid\":2,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));

        int indexed = service.replaceAll(List.of(course(" Lập trình Java ", "Đồ án")));

        m.server.verify();
        assertThat(indexed).isEqualTo(1);
    }

    @Test
    void replaceAllDedupesSameCourseAcrossClasses() {
        expectClear(1);
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents?primaryKey=id"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(expectedId("Cơ sở dữ liệu", "")))
                .andExpect(jsonPath("$[0].subtopic").value(""))
                .andExpect(jsonPath("$[1].id").value(expectedId("Cơ sở dữ liệu", "Thực hành")))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":2}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/2"))
                .andRespond(withSuccess("{\"uid\":2,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));

        int indexed = service.replaceAll(List.of(
                course("Cơ sở dữ liệu", null),
                course("Cơ sở dữ liệu", "null"),
                course("Cơ sở dữ liệu", "Thực hành"),
                course("Cơ sở dữ liệu", " Thực hành ")));

        m.server.verify();
        assertThat(indexed).isEqualTo(2);
    }

    @Test
    void replaceAllAddsInBatchesAndWaitsForEach() {
        int total = CourseSearchService.BATCH_SIZE * 2 + 5;
        List<Course> courses = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            courses.add(course("Môn " + i, null));
        }
        expectClear(1);
        int[] sizes = {CourseSearchService.BATCH_SIZE, CourseSearchService.BATCH_SIZE, 5};
        for (int b = 0; b < sizes.length; b++) {
            long task = 10 + b;
            m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents?primaryKey=id"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(jsonPath("$.length()").value(sizes[b]))
                    .andExpect(jsonPath("$[0].courseName").value("Môn " + (b * CourseSearchService.BATCH_SIZE)))
                    .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"taskUid\":" + task + "}"));
            m.server.expect(once(), requestTo(BASE + "/tasks/" + task))
                    .andRespond(withSuccess("{\"uid\":" + task + ",\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));
        }

        assertThat(service.replaceAll(courses)).isEqualTo(total);
        m.server.verify();
    }

    @Test
    void replaceAllFailsWhenAddTaskFails() {
        expectClear(1);
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents?primaryKey=id"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("{\"taskUid\":2}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/2"))
                .andRespond(withSuccess("{\"uid\":2,\"status\":\"failed\",\"error\":{\"code\":\"internal\"}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.replaceAll(List.of(course("Java", null))))
                .isInstanceOf(MeilisearchException.class);
    }

    @Test
    void replaceAllWithNoCoursesOnlyClears() {
        expectClear(1);

        assertThat(service.replaceAll(List.of())).isZero();
        m.server.verify();
    }

    @Test
    void blankOrNullStringSubtopicIsDropped() {
        assertThat(CourseSearchService.normalizeSubtopic(null)).isEmpty();
        assertThat(CourseSearchService.normalizeSubtopic("  ")).isEmpty();
        assertThat(CourseSearchService.normalizeSubtopic("NULL")).isEmpty();
        assertThat(CourseSearchService.buildSearchText("Toán rời rạc", "")).isEqualTo("Toán rời rạc Toan roi rac");
        assertThat(CourseSearchService.buildSearchText("Java", "")).isEqualTo("Java");
    }

    @Test
    void foldsVietnameseDiacritics() {
        assertThat(CourseSearchService.foldDiacritics("Đại số tuyến tính – Ứng dụng"))
                .isEqualTo("Dai so tuyen tinh – Ung dung");
    }

    @Test
    void searchPostsQueryWithLimitAndReturnsHits() {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"q\":\"lap trinh\",\"limit\":100}", true))
                .andRespond(withSuccess("""
                        {"hits":[{"id":"1","courseName":"Lập trình C","subtopic":"","searchText":"Lập trình C Lap trinh C"}],
                         "query":"lap trinh","processingTimeMs":1,"estimatedTotalHits":1}""", MediaType.APPLICATION_JSON));

        List<CourseDocument> hits = service.searchByText("lap trinh");

        m.server.verify();
        assertThat(hits).containsExactly(new CourseDocument("1", "Lập trình C", "", "Lập trình C Lap trinh C"));
    }

    @Test
    void searchByNameAndSubtopicRestrictAttributes() {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/search"))
                .andExpect(content().json("{\"q\":\"java\",\"limit\":100,\"attributesToSearchOn\":[\"courseName\"]}", true))
                .andRespond(withSuccess("{\"hits\":[]}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/search"))
                .andExpect(content().json("{\"q\":\"do an\",\"limit\":100,\"attributesToSearchOn\":[\"subtopic\"]}", true))
                .andRespond(withSuccess("{\"hits\":[]}", MediaType.APPLICATION_JSON));

        assertThat(service.searchByCourseName("java")).isEmpty();
        assertThat(service.searchBySubtopic("do an")).isEmpty();
        m.server.verify();
    }

    @Test
    void searchOnMissingIndexReturnsEmpty() {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/search"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"index_not_found\"}"));

        assertThat(service.searchByText("java")).isEmpty();
    }

    @Test
    void clearDeletesAllDocumentsAndWaitsForTask() {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskUid\":9,\"status\":\"enqueued\"}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/9"))
                .andRespond(withSuccess("{\"uid\":9,\"status\":\"enqueued\"}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/tasks/9"))
                .andRespond(withSuccess("{\"uid\":9,\"status\":\"processing\"}", MediaType.APPLICATION_JSON));
        m.server.expect(once(), requestTo(BASE + "/tasks/9"))
                .andRespond(withSuccess("{\"uid\":9,\"status\":\"succeeded\"}", MediaType.APPLICATION_JSON));

        service.clearAllCourses();

        m.server.verify();
    }

    @Test
    void clearOnMissingIndexIsOk() {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("{\"taskUid\":4}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/4"))
                .andRespond(withSuccess("{\"uid\":4,\"status\":\"failed\",\"error\":{\"code\":\"index_not_found\"}}",
                        MediaType.APPLICATION_JSON));

        service.clearAllCourses();
        m.server.verify();
    }

    @Test
    void clearFailsWhenTaskFails() {
        m.server.expect(once(), requestTo(BASE + "/indexes/courses/documents"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("{\"taskUid\":4}"));
        m.server.expect(once(), requestTo(BASE + "/tasks/4"))
                .andRespond(withSuccess("{\"uid\":4,\"status\":\"failed\",\"error\":{\"code\":\"internal\"}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.clearAllCourses()).isInstanceOf(MeilisearchException.class);
    }
}
