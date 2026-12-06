package com.example.user_service.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.example.user_service.entity.Schedule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Golden tests: the expected JSON files in {@code src/test/resources/import/} were produced by the
 * old Python {@code vku_data_processor/scripts/process_course.py} from the same workbooks. That
 * script kept raw names such as "Tiếng Anh chuyên ngành 1 (IT)"; the parser now cleans names like
 * the timetable import ({@link CourseNames}), so the test applies the same cleaning to the golden
 * entries before comparing.
 */
class CourseCatalogExcelParserTest {

    private final CourseCatalogExcelParser parser = new CourseCatalogExcelParser();
    private final ObjectMapper mapper = new ObjectMapper();

    @ParameterizedTest
    @CsvSource({
        "catalog_hk1_26-27.xlsx, catalog_hk1_26-27.expected.json, 2026-2027, semester_1, 1039",
        // older layout with "19SE1->SE5" ranges
        "catalog_hk1_25-26.xlsx, catalog_hk1_25-26.expected.json, 2025-2026, semester_1, 1072",
        "catalog_hk2_25-26.xlsx, catalog_hk2_25-26.expected.json, 2025-2026, semester_2, 949",
    })
    void matchesPythonOutput(String input, String expected, String year, String semester, int entries)
            throws Exception {
        CourseCatalog catalog;
        try (InputStream in = TimetableExcelParserTest.resource(input)) {
            catalog = parser.parse(in);
        }
        JsonNode actual = mapper.valueToTree(catalog);
        JsonNode golden;
        try (InputStream in = TimetableExcelParserTest.resource(expected)) {
            golden = cleanNames(mapper.readTree(in));
        }

        assertThat(catalog.academicYear()).isEqualTo(year);
        assertThat(catalog.semesters()).containsOnlyKeys(semester);
        int count = catalog.semesters().get(semester).values().stream()
            .flatMap(c -> c.values().stream()).mapToInt(List::size).sum();
        assertThat(count).isEqualTo(entries);

        // Same tree, same order of cohorts / classes / courses
        JsonNode goldenSem = golden.get("semesters").get(semester);
        JsonNode actualSem = actual.get("semesters").get(semester);
        assertThat(fieldNames(actualSem)).isEqualTo(fieldNames(goldenSem));
        for (String cohort : fieldNames(goldenSem)) {
            assertThat(fieldNames(actualSem.get(cohort))).as(cohort).isEqualTo(fieldNames(goldenSem.get(cohort)));
            for (String cls : fieldNames(goldenSem.get(cohort))) {
                assertThat(actualSem.get(cohort).get(cls)).as(cls).isEqualTo(goldenSem.get(cohort).get(cls));
            }
        }
        assertThat(actual).isEqualTo(golden);
    }

    @Test
    void cleansCourseNamesLikeTheTimetable() {
        assertThat(CourseNames.name("Tiếng Anh chuyên ngành 1 (IT)")).isEqualTo("Tiếng Anh chuyên ngành 1");
        assertThat(CourseNames.name("Đề án 2 (BA)")).isEqualTo("Đề án 2");
        assertThat(CourseNames.name("Thiết kế hình hiệu (TV intro)")).isEqualTo("Thiết kế hình hiệu");
        assertThat(CourseNames.name("Truyền thông marketing tích hợp (IMC)"))
            .isEqualTo("Truyền thông marketing tích hợp");
        assertThat(CourseNames.name("Hệ thống số - A")).isEqualTo("Hệ thống số - A");
        assertThat(CourseNames.name("Đề án 1_Phân tích và đề xuất kế hoạch Marketing Mix")).isEqualTo("Đề án 1");
        assertThat(CourseNames.subtopic("Đề án 1_Phân tích và đề xuất kế hoạch Marketing Mix"))
            .isEqualTo("Phân tích và đề xuất kế hoạch Marketing Mix");
        assertThat(CourseNames.subtopic("Tiếng Anh chuyên ngành 1 (IT)")).isEmpty();

        // "Ghi chú" wins over the name's "_subtopic"; neither → null
        assertThat(CourseCatalogExcelParser.subtopic("Đề án 5_Dữ liệu lớn trong tài chính", ""))
            .isEqualTo("Dữ liệu lớn trong tài chính");
        assertThat(CourseCatalogExcelParser.subtopic("Đề án 5_Dữ liệu lớn", "Tự chọn - Khác")).isEqualTo("Khác");
        assertThat(CourseCatalogExcelParser.subtopic("Chuyên đề 1 (IT)", "")).isNull();
    }

    @Test
    void parsedRowsHaveCleanNames() {
        List<List<Object>> rows = List.of(
            List.of("DANH MỤC HỌC KỲ 1 NĂM HỌC 2025 - 2026"),
            row("STT", "Tên học phần", "Số tín chỉ", null, null, "Ghi chú", "Lớp"),
            row(null, null, "LT", "TH/BT", "Tổng", null, null),
            row(1.0, "Tiếng Anh chuyên ngành 1 (IT)", 3.0, 0.0, 3.0, null, "23IT1"),
            row(2.0, "Tiếng Anh chuyên ngành 1 (CE)", 3.0, 0.0, 3.0, null, "23CE1"),
            row(3.0, "Đề án 1_Phân tích", 2.0, 0.0, 2.0, null, "23BA1"),
            row(4.0, "Hệ thống số - A", 3.0, 0.0, 3.0, null, "23CE1"));
        CourseCatalog catalog = parser.parseRows(rows);
        var cohort = catalog.semesters().get("semester_1").get("23");
        assertThat(cohort.get("23IT1")).containsExactly(
            new CourseCatalog.Entry("Tiếng Anh chuyên ngành 1", 3, 0, 3, null));
        assertThat(cohort.get("23CE1")).containsExactly(
            new CourseCatalog.Entry("Tiếng Anh chuyên ngành 1", 3, 0, 3, null),
            new CourseCatalog.Entry("Hệ thống số - A", 3, 0, 3, null));
        assertThat(cohort.get("23BA1")).containsExactly(
            new CourseCatalog.Entry("Đề án 1", 2, 0, 2, "Phân tích"));
    }

    /** Every cleaned "… chuyên ngành …" catalog name is a course name the timetable import stores. */
    @Test
    void specialisedCourseNamesMatchTheTimetable() throws Exception {
        CourseCatalog catalog;
        try (InputStream in = TimetableExcelParserTest.resource("catalog_hk1_25-26.xlsx")) {
            catalog = parser.parse(in);
        }
        Set<String> timetable;
        try (InputStream in = TimetableExcelParserTest.resource("daotao.xlsx")) {
            timetable = new TimetableExcelParser().parse(in).stream()
                .map(Schedule::getCourseName).collect(Collectors.toSet());
        }
        Set<String> specialised = catalog.semesters().values().stream()
            .flatMap(sem -> sem.values().stream())
            .flatMap(cohort -> cohort.values().stream())
            .flatMap(List::stream)
            .map(CourseCatalog.Entry::courseName)
            .filter(n -> n.contains("chuyên ngành"))
            .collect(Collectors.toSet());
        assertThat(specialised).contains("Tiếng Anh chuyên ngành 1", "Đồ án chuyên ngành 2");
        assertThat(timetable).containsAll(specialised);
    }

    @Test
    void expandsClassLists() {
        assertThat(CourseCatalogExcelParser.parseClassList("22GIT-KS,22SE1,2,22KIT-KS"))
            .containsExactly("22GIT-KS", "22SE1", "22SE2", "22KIT-KS");
        assertThat(CourseCatalogExcelParser.parseClassList("23GITB,23SE4,5"))
            .containsExactly("23GITB", "23SE4", "23SE5");
        assertThat(CourseCatalogExcelParser.parseClassList("22IC-KS; 22ES-KS, 22IC-KS"))
            .containsExactly("22IC-KS", "22ES-KS");
        assertThat(CourseCatalogExcelParser.parseClassList("19SE1->SE5"))
            .containsExactly("19SE1", "19SE2", "19SE3", "19SE4", "19SE5");
        assertThat(CourseCatalogExcelParser.parseClassList("22SE1->2,3"))
            .containsExactly("22SE1", "22SE2", "22SE3");
        // orphan number, number after a code without trailing digits, bad range
        assertThat(CourseCatalogExcelParser.parseClassList("2,22GIT-KS,3,22SE5->3"))
            .containsExactly("22GIT-KS", "22SE5->3");
    }

    @Test
    void cleansSubtopic() {
        assertThat(CourseCatalogExcelParser.cleanSubtopic("")).isNull();
        assertThat(CourseCatalogExcelParser.cleanSubtopic(" Tự chọn ")).isNull();
        assertThat(CourseCatalogExcelParser.cleanSubtopic("TỰ CHỌN - Công nghệ Blockchain"))
            .isEqualTo("Công nghệ Blockchain");
        assertThat(CourseCatalogExcelParser.cleanSubtopic("Tự chọn: Học máy")).isEqualTo("Học máy");
    }

    @Test
    void readsTitleMetadata() {
        String title = "DANH MỤC HỌC PHẦN GIẢNG DẠY HỌC KỲ 2 NĂM HỌC 2025 – 2026";
        assertThat(CourseCatalogExcelParser.academicYear(title)).isEqualTo("2025-2026");
        assertThat(CourseCatalogExcelParser.semesterNo(title)).isEqualTo(2);
        assertThat(CourseCatalogExcelParser.academicYear("x")).isEqualTo("UNKNOWN");
        assertThat(CourseCatalogExcelParser.semesterNo("x")).isZero();
    }

    @Test
    void refusesNonExcelFiles() {
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream("a,b\n".getBytes(StandardCharsets.UTF_8))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    /** Applies {@link CourseNames} to the Python output, then drops entries that became duplicates. */
    private JsonNode cleanNames(JsonNode golden) {
        for (JsonNode semester : golden.get("semesters")) {
            for (JsonNode cohort : semester) {
                Iterator<String> classes = cohort.fieldNames();
                List<String> names = new ArrayList<>();
                classes.forEachRemaining(names::add);
                for (String cls : names) {
                    ArrayNode cleaned = mapper.createArrayNode();
                    for (JsonNode e : cohort.get(cls)) {
                        ObjectNode entry = e.deepCopy();
                        String raw = entry.get("course_name").asText();
                        entry.put("course_name", CourseNames.name(raw));
                        String sub = CourseNames.subtopic(raw).strip();
                        if (entry.get("subtopic").isNull() && !sub.isEmpty()) {
                            entry.put("subtopic", sub);
                        }
                        boolean dup = false;
                        for (JsonNode seen : cleaned) {
                            dup |= seen.equals(entry);
                        }
                        if (!dup) {
                            cleaned.add(entry);
                        }
                    }
                    ((ObjectNode) cohort).set(cls, cleaned);
                }
            }
        }
        return golden;
    }

    private static List<Object> row(Object... values) {
        return java.util.Arrays.asList(values);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        Iterator<String> it = node.fieldNames();
        it.forEachRemaining(names::add);
        return names;
    }
}
