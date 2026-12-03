package com.example.user_service.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Golden tests: the expected JSON files in {@code src/test/resources/import/} were produced by the
 * old Python {@code vku_data_processor/scripts/process_course.py} from the same workbooks.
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
            golden = mapper.readTree(in);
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

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        Iterator<String> it = node.fieldNames();
        it.forEachRemaining(names::add);
        return names;
    }
}
