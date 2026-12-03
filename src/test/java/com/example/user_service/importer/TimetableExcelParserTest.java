package com.example.user_service.importer;

import com.example.user_service.entity.Schedule;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Golden tests: the expected CSVs in {@code src/test/resources/import/} were produced by the old
 * Python {@code vku_data_processor/scripts/process_classes.py} from the same inputs, and are read
 * the way the old ScheduleImportService read the processor's CSV.
 */
class TimetableExcelParserTest {

    private static final String HEADER = "Tên lớp học phần,Giảng viên,Thời khóa biểu,Phòng học,Tuần học,Sỉ số";

    private final TimetableExcelParser parser = new TimetableExcelParser();

    @ParameterizedTest
    @CsvSource({
        "tkb_ai.xlsx, tkb_ai.expected.csv, 748",
        "daotao.xlsx, daotao.expected.csv, 1638",
        // CSV input (tkb_ai.xlsx saved as CSV by pandas); the script gives the same output
        "tkb_ai.csv,  tkb_ai.expected.csv, 748",
    })
    void matchesPythonOutput(String input, String expected, int rows) throws Exception {
        List<Schedule> actual;
        try (InputStream in = resource(input)) {
            actual = parser.parse(in);
        }
        List<Schedule> golden = readExpectedCsv(expected);

        assertThat(golden).hasSize(rows);
        assertThat(actual).hasSize(rows);
        for (int i = 0; i < rows; i++) {
            assertThat(actual.get(i)).as("%s row %d", input, i + 2).isEqualTo(golden.get(i));
        }
    }

    @Test
    void parsesClassNamesLikeTheScript() {
        assertThat(TimetableExcelParser.processClassName("Lập trình Java (SE)(3)_TA_22SE1,2_ML"))
            .isEqualTo(new TimetableExcelParser.ClassName("Lập trình Java", 3, "Tiếng Anh", "SE", "22SE1,2_ML"));
        assertThat(TimetableExcelParser.processClassName("GDTC 2 (Bóng chuyền)-04"))
            .isEqualTo(new TimetableExcelParser.ClassName("GDTC 2", 4, "Tiếng Việt", "", "Bóng chuyền"));
        assertThat(TimetableExcelParser.processClassName("GDTC 1"))
            .isEqualTo(new TimetableExcelParser.ClassName("GDTC 1", null, "Tiếng Việt", "", "Không có"));
        // (XX) is not a valid major; "-07" keeps 7
        assertThat(TimetableExcelParser.processClassName("Đồ án (XX)(-07)"))
            .isEqualTo(new TimetableExcelParser.ClassName("Đồ án", 7, "Tiếng Việt", "", ""));
    }

    @Test
    void splitsSubtopicLevel2() {
        assertThat(TimetableExcelParser.processSubtopicLevel2("")).containsExactly("", "");
        assertThat(TimetableExcelParser.processSubtopicLevel2("KIT")).containsExactly("KIT", "");
        assertThat(TimetableExcelParser.processSubtopicLevel2("1 tín chỉ")).containsExactly("", "1 tín chỉ");
        assertThat(TimetableExcelParser.processSubtopicLevel2("22SE1,2_ML")).containsExactly("22SE1, 2", "");
        assertThat(TimetableExcelParser.processSubtopicLevel2("22SE1_Học máy_x")).containsExactly("22SE1", "Học máy");
    }

    @Test
    void expandsPeriodsAsPythonListText() {
        assertThat(TimetableExcelParser.processSchedule("Thứ Hai | \t\tTiết 1->3,5"))
            .containsExactly("Thứ Hai", "[1, 2, 3, 5]");
        assertThat(TimetableExcelParser.processSchedule("Thứ _ | Tiết _")).containsExactly("Thứ _", "[]");
        assertThat(TimetableExcelParser.processSchedule("Thứ Ba | Tiết 1->2->3")).containsExactly("Thứ Ba", "[]");
        assertThat(TimetableExcelParser.processSchedule("Thứ Ba | Tiết 1,")).containsExactly("Thứ Ba", "[]");
    }

    @Test
    void splitsRooms() {
        assertThat(TimetableExcelParser.processRoom(" K.A107 ")).containsExactly("K", "A107");
        assertThat(TimetableExcelParser.processRoom("(Chọn)")).containsExactly("(Chọn)", "");
        assertThat(TimetableExcelParser.processRoom("_")).containsExactly("Khác", "_");
        assertThat(TimetableExcelParser.processRoom("D2-104")).containsExactly("Khác", "D2-104");
    }

    // ------------------------------------------------------------------ fixed Python bugs

    @Test
    void emptyCellsGiveEmptyTextNotNan() throws Exception {
        // Python: str(NaN) → name "nan", room "Khác"/"nan"
        List<Schedule> rows = parser.parse(xlsx(new Object[][]{
            {"Tên lớp học phần", "Giảng viên", "Thời khóa biểu", "Phòng học", "Tuần học", "Sỉ số"},
            {"Lập trình Java (1)", null, null, null, null, null},
            {null, "TS. A", "Thứ Hai | Tiết 1->2", "K.A101", "1->15", 40.0},
        }));
        assertThat(rows).hasSize(2);
        Schedule a = rows.get(0);
        assertThat(a.getCourseName()).isEqualTo("Lập trình Java");
        assertThat(a.getClassNumber()).isEqualTo(1);
        assertThat(a.getInstructor()).isEmpty();
        assertThat(a.getDayOfWeek()).isEmpty();
        assertThat(a.getPeriods()).isEqualTo("[]");
        assertThat(a.getLocation()).isEmpty();
        assertThat(a.getRoomNumber()).isEmpty();
        assertThat(a.getWeeks()).isEmpty();
        assertThat(a.getCapacity()).isNull();
        Schedule b = rows.get(1);
        assertThat(b.getCourseName()).isEmpty();
        assertThat(b.getLanguage()).isEmpty();
        assertThat(b.getClassNumber()).isNull();
        assertThat(b.getCapacity()).isEqualTo(40);
    }

    @Test
    void zeroOrDashClassNumberDoesNotAbortTheFile() throws Exception {
        // Python: int("0".lstrip("-0")) → ValueError, the whole import failed
        List<Schedule> rows = parser.parse(xlsx(new Object[][]{
            {"Tên lớp học phần", "Giảng viên", "Thời khóa biểu", "Phòng học", "Tuần học", "Sỉ số"},
            {"Đồ án (0)", "A", "Thứ _", "_", "1", 1.0},
            {"Đồ án (-)", "A", "Thứ _", "_", "1", 1.0},
            {"Đồ án (1-2)", "A", "Thứ _", "_", "1", 1.0},
            {"Đồ án (2)", "A", "Thứ _", "_", "1", 1.0},
        }));
        assertThat(rows).extracting(Schedule::getClassNumber).containsExactly(null, null, null, 2);
        assertThat(rows).extracting(Schedule::getCourseName).containsOnly("Đồ án");
    }

    @Test
    void blankRowsAreSkipped() throws Exception {
        String csv = HEADER + "\n,,,,,\nA (1),B,Thứ Hai | Tiết 1,K.A1,1,2\n";
        assertThat(parser.parse(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)))).hasSize(1);
    }

    // ------------------------------------------------------------------ input formats

    @Test
    void readsXlsWorkbooks() throws Exception {
        try (Workbook wb = new HSSFWorkbook()) {
            Sheet sheet = wb.createSheet();
            String[] header = HEADER.split(",");
            Row h = sheet.createRow(0);
            for (int i = 0; i < header.length; i++) h.createCell(i).setCellValue(header[i]);
            Row r = sheet.createRow(1);
            r.createCell(0).setCellValue("Học máy (2)_TA");
            r.createCell(1).setCellValue("TS. B");
            r.createCell(2).setCellValue("Thứ Sáu | Tiết 6->8");
            r.createCell(3).setCellValue("V.A304");
            r.createCell(4).setCellValue("4->16");
            r.createCell(5).setCellValue(60);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            Schedule s = parser.parse(new ByteArrayInputStream(out.toByteArray())).get(0);
            assertThat(s.getCourseName()).isEqualTo("Học máy");
            assertThat(s.getLanguage()).isEqualTo("Tiếng Anh");
            assertThat(s.getPeriods()).isEqualTo("[6, 7, 8]");
            assertThat(s.getLocation()).isEqualTo("V");
            assertThat(s.getCapacity()).isEqualTo(60);
        }
    }

    @Test
    void readsUtf8CsvWithBomAndFallsBackToLatin1() throws Exception {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] utf8 = concat(bom, (HEADER + "\nA (1),B,Thứ Hai | Tiết 1,K.A1,1,2\n").getBytes(StandardCharsets.UTF_8));
        assertThat(parser.parse(new ByteArrayInputStream(utf8))).singleElement()
            .extracting(Schedule::getDayOfWeek).isEqualTo("Thứ Hai");

        // Not valid UTF-8 → whole file decoded as Latin-1 (like the script), so the Vietnamese
        // headers no longer match and the file is refused, as it was by the script (KeyError)
        byte[] mixed = concat(HEADER.getBytes(StandardCharsets.UTF_8),
            "\nCaf\u00e9 (1),A,B,C,D,1\n".getBytes(StandardCharsets.ISO_8859_1));
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(mixed)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Thiếu cột");
    }

    @Test
    void missingColumnsAreReported() {
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream("Tên lớp học phần\nA\n".getBytes(StandardCharsets.UTF_8))))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Giảng viên");
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream((HEADER + "\n").getBytes(StandardCharsets.UTF_8))))
            .hasMessageContaining("Dữ liệu không có");
    }

    // ------------------------------------------------------------------ helpers

    static InputStream resource(String name) {
        InputStream in = TimetableExcelParserTest.class.getResourceAsStream("/import/" + name);
        assertThat(in).as(name).isNotNull();
        return in;
    }

    /** Mapping of the old ScheduleImportService (CSV from the data processor → Schedule). */
    private static List<Schedule> readExpectedCsv(String name) throws Exception {
        List<Schedule> out = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(resource(name), StandardCharsets.UTF_8);
             CSVParser csv = new CSVParser(reader, CSVFormat.DEFAULT.builder()
                 .setHeader().setSkipHeaderRecord(true).setIgnoreSurroundingSpaces(true).setTrim(true).build())) {
            for (CSVRecord r : csv) {
                Schedule s = new Schedule();
                s.setCourseName(r.get("Tên học phần"));
                s.setClassNumber(parseInteger(r.get("Lớp")));
                s.setLanguage(r.get("Ngôn ngữ"));
                s.setMajor(r.get("Chuyên ngành"));
                s.setClassGroup(r.get("Lớp theo học"));
                s.setSubtopic(r.get("Chủ đề phụ"));
                s.setInstructor(r.get("Giảng viên"));
                s.setDayOfWeek(r.get("Thứ"));
                s.setPeriods(r.get("Tiết"));
                s.setLocation(r.get("Khu vực"));
                s.setRoomNumber(r.get("Số phòng"));
                s.setWeeks(r.get("Tuần học"));
                s.setCapacity(parseInteger(r.get("Sỉ số")));
                out.add(s);
            }
        }
        return out;
    }

    private static Integer parseInteger(String v) {
        return v == null || v.isEmpty() ? null : Integer.parseInt(v);
    }

    private static InputStream xlsx(Object[][] cells) throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet();
            for (int r = 0; r < cells.length; r++) {
                Row row = sheet.createRow(r);
                for (int c = 0; c < cells[r].length; c++) {
                    Object v = cells[r][c];
                    if (v instanceof String s) row.createCell(c).setCellValue(s);
                    else if (v instanceof Double d) row.createCell(c).setCellValue(d);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        }
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
