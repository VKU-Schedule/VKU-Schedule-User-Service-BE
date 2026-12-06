package com.example.user_service.importer;

import org.apache.poi.poifs.filesystem.FileMagic;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.example.user_service.importer.SheetRows.get;
import static com.example.user_service.importer.SheetRows.pyIsDigit;
import static com.example.user_service.importer.SheetRows.pyStrip;
import static com.example.user_service.importer.SheetRows.safeFloat;
import static com.example.user_service.importer.SheetRows.text;

/**
 * Turns the "Danh mục các học phần giảng dạy" workbook (.xlsx / .xls) into a {@link CourseCatalog}.
 *
 * <p>Java port of {@code vku_data_processor/scripts/process_course.py}. The first sheet holds a
 * title ("... HỌC KỲ 1 NĂM HỌC 2026 - 2027") near the top and one or more course tables:
 * <pre>
 *   STT | Tên học phần | Số tín chỉ |       |      | Ghi chú | | &lt;lớp&gt;
 *       |              | LT         | TH/BT | Tổng |         | |
 *   1   | ...          | 2          | 0     | 2    | &lt;chủ đề&gt;| | 22GIT-KS,22SE1,2
 * </pre>
 * A table starts at a row containing "Tên học phần"; the next row holds LT / TH / Tổng. The class
 * column is the column right of "Ghi chú" whose cells look most like class codes. A class cell is a
 * list such as {@code 22GIT-KS,22SE1,2} (a bare number reuses the previous prefix), or the older
 * {@code 19SE1->SE5} / {@code 22SE1->2} ranges.
 */
@Component
public class CourseCatalogExcelParser {

    private static final int PY = Pattern.UNICODE_CHARACTER_CLASS | Pattern.UNIX_LINES;
    private static final int PY_I = PY | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    static final Pattern CLASS_RE = Pattern.compile("^\\d{2}[A-Za-z]", PY);
    static final int TITLE_SCAN_ROWS = 20;
    private static final Pattern YEAR = Pattern.compile("NĂM\\s*HỌC\\s+(\\d{4})\\s*[-–]\\s*(\\d{4})", PY_I);
    private static final Pattern SEMESTER = Pattern.compile("HỌC\\s*KỲ\\s+(\\d+)", PY_I);
    private static final Pattern ELECTIVE = Pattern.compile("^tự\\s*chọn\\s*[-–:]?\\s*", PY_I);
    private static final Pattern RANGE_SIDE = Pattern.compile("([A-Za-z0-9_-]*?)(\\d+)", PY);
    private static final Pattern TRAILING_NUMBER = Pattern.compile("(.*?)\\d+", PY);
    private static final Pattern LEADING_NUMBER = Pattern.compile("(\\d+)", PY);
    private static final Pattern CLASS_SEPARATOR = Pattern.compile("[,;]");

    /** One course table: data row range and column indexes. */
    record Block(int dataStart, int dataEnd, int colCourse, int colLt, int colTh, int colTotal,
                 int colNote, int colClass) {
    }

    /** A course row before class expansion. */
    record CourseRow(CourseCatalog.Entry entry, String classes) {
    }

    public CourseCatalog parse(InputStream input) throws IOException {
        InputStream in = FileMagic.prepareToCheckMagic(input);
        if (!SheetRows.isWorkbook(in)) {
            throw new IllegalArgumentException("File danh mục học phần phải là Excel (.xlsx hoặc .xls).");
        }
        return parseRows(SheetRows.readWorkbook(in));
    }

    CourseCatalog parseRows(List<List<Object>> rows) {
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("File danh mục học phần không có dữ liệu.");
        }
        String title = findTitle(rows);
        String academicYear = academicYear(title);
        int semesterNo = semesterNo(title);
        List<CourseRow> courses = extractCourses(rows, detectBlocks(rows));
        return buildResult(courses, academicYear, semesterNo);
    }

    // ------------------------------------------------------------------ metadata

    static String findTitle(List<List<Object>> rows) {
        for (int i = 0; i < Math.min(TITLE_SCAN_ROWS, rows.size()); i++) {
            for (Object v : rows.get(i)) {
                String t = text(v);
                String up = t.toUpperCase(Locale.ROOT);
                if (up.contains("HỌC KỲ") && up.contains("NĂM HỌC")) {
                    return t;
                }
            }
        }
        return text(get(rows.get(0), 0));
    }

    static String academicYear(String title) {
        Matcher m = YEAR.matcher(title);
        return m.find() ? m.group(1) + "-" + m.group(2) : "UNKNOWN";
    }

    static int semesterNo(String title) {
        Matcher m = SEMESTER.matcher(title);
        return m.find() ? new BigInteger(m.group(1)).intValue() : 0;
    }

    // ------------------------------------------------------------------ tables

    private static String norm(Object v) {
        return text(v).toLowerCase(Locale.ROOT);
    }

    private static int width(List<List<Object>> rows) {
        return rows.stream().mapToInt(List::size).max().orElse(0);
    }

    private static Integer findCol(List<Object> row, int width, Predicate<String> pred) {
        for (int c = 0; c < width; c++) {
            if (pred.test(norm(get(row, c)))) {
                return c;
            }
        }
        return null;
    }

    static List<Block> detectBlocks(List<List<Object>> rows) {
        int nRows = rows.size();
        int width = width(rows);
        List<Integer> headerRows = new ArrayList<>();
        for (int i = 0; i < nRows; i++) {
            if (rows.get(i).stream().anyMatch(v -> norm(v).contains("tên học phần"))) {
                headerRows.add(i);
            }
        }
        if (headerRows.isEmpty()) {
            throw new IllegalArgumentException("Cannot find header row: no cell containing 'Tên học phần'.");
        }

        List<Block> blocks = new ArrayList<>();
        for (int idx = 0; idx < headerRows.size(); idx++) {
            int h = headerRows.get(idx);
            int end = idx + 1 < headerRows.size() ? headerRows.get(idx + 1) : nRows;
            if (h + 1 >= nRows) {
                throw new IllegalArgumentException("File ends right after the header row " + (h + 1) + ".");
            }
            List<Object> hRow = rows.get(h);
            List<Object> sRow = rows.get(h + 1);
            Integer colCourse = findCol(hRow, width, v -> v.contains("tên học phần"));
            Integer colNote = findCol(hRow, width, v -> v.contains("ghi chú") || v.contains("ghi chu"));
            Integer colLt = findCol(sRow, width, v -> v.startsWith("lt"));
            Integer colTh = findCol(sRow, width, v -> v.startsWith("th"));
            Integer colTotal = findCol(sRow, width, v -> v.startsWith("tổng") || v.startsWith("tong"));

            List<String> missing = new ArrayList<>();
            if (colNote == null) missing.add("Ghi chú");
            if (colLt == null) missing.add("LT");
            if (colTh == null) missing.add("TH");
            if (colTotal == null) missing.add("Tổng");
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException(
                    "Table at row " + (h + 1) + ": cannot locate column(s) " + String.join(", ", missing) + ".");
            }
            Integer colClass = detectClassCol(rows, h, end, colNote, width);
            if (colClass == null) {
                throw new IllegalArgumentException("Table at row " + (h + 1) + ": cannot locate the class column.");
            }
            blocks.add(new Block(h + 2, end, colCourse, colLt, colTh, colTotal, colNote, colClass));
        }
        return blocks;
    }

    /** Column right of "Ghi chú" whose cells look most like class codes (first one on a tie). */
    private static Integer detectClassCol(List<List<Object>> rows, int start, int end, int afterCol, int width) {
        Integer best = null;
        int bestHits = 0;
        for (int c = afterCol + 1; c < width; c++) {
            int hits = 0;
            for (int r = start; r < end; r++) {
                if (CLASS_RE.matcher(text(get(rows.get(r), c))).lookingAt()) {
                    hits++;
                }
            }
            if (hits > bestHits) {
                best = c;
                bestHits = hits;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ rows

    /** "Ghi chú" → subtopic: "" / "Tự chọn" → null, "Tự chọn - X" → "X". */
    static String cleanSubtopic(String note) {
        String value = pyStrip(ELECTIVE.matcher(pyStrip(note)).replaceFirst(""));
        return value.isEmpty() ? null : value;
    }

    /** Subtopic from "Ghi chú", else from the name ("Đề án 1_Phân tích …" → "Phân tích …"). */
    static String subtopic(String rawName, String note) {
        String fromNote = cleanSubtopic(note);
        return fromNote != null ? fromNote : cleanSubtopic(CourseNames.subtopic(rawName));
    }

    private static boolean isCourseRow(String name, String cls) {
        if (name.isEmpty()) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("tổng") || lower.equals("tong") || lower.equals("tên học phần")) {
            return false;
        }
        return !cls.isEmpty();
    }

    static List<CourseRow> extractCourses(List<List<Object>> rows, List<Block> blocks) {
        List<CourseRow> records = new ArrayList<>();
        for (Block b : blocks) {
            for (int r = b.dataStart(); r < b.dataEnd(); r++) {
                List<Object> row = rows.get(r);
                String name = text(get(row, b.colCourse()));
                String cls = text(get(row, b.colClass()));
                if (!isCourseRow(name, cls)) {
                    continue;
                }
                CourseCatalog.Entry entry = new CourseCatalog.Entry(
                    CourseNames.name(name),
                    safeFloat(get(row, b.colLt())),
                    safeFloat(get(row, b.colTh())),
                    safeFloat(get(row, b.colTotal())),
                    subtopic(name, text(get(row, b.colNote()))));
                records.add(new CourseRow(entry, cls));
            }
        }
        return records;
    }

    // ------------------------------------------------------------------ class lists

    /** "19SE1->SE5" → 19SE1..19SE5, "22SE1->2" → 22SE1, 22SE2; no arrow → as is. */
    static List<String> expandClassToken(String token) {
        token = pyStrip(token);
        if (!token.contains("->")) {
            return token.isEmpty() ? List.of() : List.of(token);
        }
        int arrow = token.indexOf("->");
        String left = pyStrip(token.substring(0, arrow));
        String right = pyStrip(token.substring(arrow + 2));

        Matcher mLeft = RANGE_SIDE.matcher(left);
        if (!mLeft.matches()) {
            return List.of(token);
        }
        String leftPrefix = mLeft.group(1);
        BigInteger start = new BigInteger(mLeft.group(2));
        BigInteger end;
        if (pyIsDigit(right)) {
            end = new BigInteger(right);
        } else {
            Matcher mRight = RANGE_SIDE.matcher(right);
            if (!mRight.matches()) {
                return List.of(token);
            }
            String rightPrefix = mRight.group(1);
            end = new BigInteger(mRight.group(2));
            if (!leftPrefix.endsWith(rightPrefix) && !rightPrefix.isEmpty()) {
                return List.of(token);
            }
        }
        if (end.compareTo(start) < 0) {
            return List.of(token);
        }
        List<String> out = new ArrayList<>();
        for (BigInteger i = start; i.compareTo(end) <= 0; i = i.add(BigInteger.ONE)) {
            out.add(leftPrefix + i);
        }
        return out;
    }

    /**
     * "22GIT-KS,22SE1,2,22AD" → [22GIT-KS, 22SE1, 22SE2, 22AD]. A bare-number token reuses the
     * prefix of the previous class (22SE1 → 22SE); duplicates are dropped.
     */
    static List<String> parseClassList(String raw) {
        List<String> classes = new ArrayList<>();
        String prefix = null;
        for (String part : CLASS_SEPARATOR.split(raw, -1)) {
            String tok = pyStrip(part);
            if (tok.isEmpty()) {
                continue;
            }
            if (pyIsDigit(tok)) {
                if (prefix != null) {
                    classes.add(prefix + tok);
                }
                continue;
            }
            List<String> expanded = expandClassToken(tok);
            classes.addAll(expanded);
            Matcher m = expanded.isEmpty() ? null : TRAILING_NUMBER.matcher(expanded.get(expanded.size() - 1));
            // Only codes ending in a number after letters (22SE1) define a prefix
            prefix = m != null && m.matches() && CLASS_RE.matcher(m.group(1)).lookingAt() ? m.group(1) : null;
        }
        return new ArrayList<>(new LinkedHashSet<>(classes));
    }

    static String cohortKey(String className) {
        Matcher m = LEADING_NUMBER.matcher(className);
        return m.lookingAt() ? new BigInteger(m.group(1)).toString() : "unknown";
    }

    static CourseCatalog buildResult(List<CourseRow> courses, String academicYear, int semesterNo) {
        String semesterKey = semesterNo > 0 ? "semester_" + semesterNo : "semester_unknown";
        Map<String, Map<String, List<CourseCatalog.Entry>>> semester = new LinkedHashMap<>();
        for (CourseRow row : courses) {
            for (String className : parseClassList(row.classes())) {
                List<CourseCatalog.Entry> list = semester
                    .computeIfAbsent(cohortKey(className), k -> new LinkedHashMap<>())
                    .computeIfAbsent(className, k -> new ArrayList<>());
                if (!list.contains(row.entry())) {
                    list.add(row.entry());
                }
            }
        }
        Map<String, Map<String, Map<String, List<CourseCatalog.Entry>>>> semesters = new LinkedHashMap<>();
        semesters.put(semesterKey, semester);
        return new CourseCatalog(academicYear, semesters);
    }
}
