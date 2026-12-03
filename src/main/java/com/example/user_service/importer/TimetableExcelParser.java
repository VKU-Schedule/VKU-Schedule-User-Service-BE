package com.example.user_service.importer;

import com.example.user_service.entity.Schedule;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.example.user_service.importer.SheetRows.get;
import static com.example.user_service.importer.SheetRows.pyIsUpper;
import static com.example.user_service.importer.SheetRows.pyStr;
import static com.example.user_service.importer.SheetRows.pyStrip;

/**
 * Turns the training office's timetable export (.xlsx / .xls, or CSV) into {@link Schedule} rows.
 *
 * <p>Java port of {@code vku_data_processor/scripts/process_classes.py}. The input has one row per
 * class section with the columns {@code Tên lớp học phần}, {@code Giảng viên},
 * {@code Thời khóa biểu}, {@code Phòng học}, {@code Tuần học}, {@code Sỉ số}. Each row gives a
 * Schedule with the 13 fields the script's CSV had. Values are trimmed as when the service used to
 * read that CSV back. {@code periods} stays text like {@code "[1, 2, 3]"}: the Scheduling Service's
 * {@code class_sync.parse_periods} reads it.
 *
 * <p>Fixes compared with the Python script: empty cells give {@code ""} instead of {@code "nan"}
 * (an empty room no longer becomes {@code Khác / nan}), a class number such as {@code (0)},
 * {@code (-)} or {@code (1-2)} gives no class number instead of aborting the whole file, and rows
 * with no value at all are skipped.
 */
@Component
public class TimetableExcelParser {

    static final Set<String> VALID_MAJORS = Set.of(
        "IT", "CE", "BA", "JIT", "KIT", "GCE", "GIC", "NS", "IR", "DA", "MC", "SE", "AD");
    static final Set<String> INVALID_ROOM = Set.of("Chưa xếp phòng", "(Chọn)", "-");

    static final String COL_CLASS_NAME = "Tên lớp học phần";
    static final String COL_INSTRUCTOR = "Giảng viên";
    static final String COL_SCHEDULE = "Thời khóa biểu";
    static final String COL_ROOM = "Phòng học";
    static final String COL_WEEKS = "Tuần học";
    static final String COL_CAPACITY = "Sỉ số";

    // Python's re is Unicode-aware (\w, \d, \s) and its '.' only excludes '\n'
    private static final int PY = Pattern.UNICODE_CHARACTER_CLASS | Pattern.UNIX_LINES;
    private static final Pattern GDTC = Pattern.compile("GDTC\\s*(\\d+)\\s*(?:\\((.*?)\\))?\\s*(?:-(\\d+))?", PY);
    private static final Pattern MAJOR = Pattern.compile("\\((\\w+)\\)", PY);
    private static final Pattern CLASS_NUMBER = Pattern.compile("\\(([-\\d]+)\\)", PY);
    private static final Pattern SUBTOPIC = Pattern.compile("_(?!TA)(.+)", PY);
    private static final Pattern NAME_JUNK = Pattern.compile("\\(.*?\\)|_.*", PY);
    private static final Pattern DAY = Pattern.compile("(Thứ \\w+)", PY);
    private static final Pattern PERIODS = Pattern.compile("Tiết ([\\d,->]+)", PY);
    private static final Pattern ROOM = Pattern.compile("([A-Z])\\.(.+)", PY);

    static final String VIETNAMESE = "Tiếng Việt";
    static final String ENGLISH = "Tiếng Anh";

    /** Result of the class-name rules: name, class number, language, major, subtopic. */
    record ClassName(String name, Integer classNumber, String language, String major, String subtopic) {
    }

    /** Parses an Excel workbook (first sheet) or, when the bytes are not a workbook, a CSV file. */
    public List<Schedule> parse(InputStream input) throws IOException {
        InputStream in = FileMagic.prepareToCheckMagic(input);
        List<List<Object>> rows = SheetRows.isWorkbook(in)
            ? SheetRows.readWorkbook(in)
            : SheetRows.readCsv(in.readAllBytes());
        return parseRows(rows);
    }

    List<Schedule> parseRows(List<List<Object>> rows) {
        if (rows.size() < 2) {
            throw new IllegalArgumentException("Dữ liệu không có trong file hoặc sheet không đúng.");
        }
        Map<String, Integer> header = new LinkedHashMap<>();
        List<Object> headerRow = rows.get(0);
        for (int c = 0; c < headerRow.size(); c++) {
            header.putIfAbsent(SheetRows.text(headerRow.get(c)), c);
        }
        StringJoiner missing = new StringJoiner(", ");
        for (String col : List.of(COL_CLASS_NAME, COL_INSTRUCTOR, COL_SCHEDULE, COL_ROOM, COL_WEEKS, COL_CAPACITY)) {
            if (!header.containsKey(col)) {
                missing.add(col);
            }
        }
        if (missing.length() > 0) {
            throw new IllegalArgumentException("Thiếu cột trong file thời khóa biểu: " + missing);
        }

        List<Schedule> schedules = new ArrayList<>();
        for (List<Object> row : rows.subList(1, rows.size())) {
            if (row.stream().allMatch(v -> v == null)) {
                continue;
            }
            schedules.add(toSchedule(row, header));
        }
        return schedules;
    }

    private Schedule toSchedule(List<Object> row, Map<String, Integer> header) {
        Object rawName = get(row, header.get(COL_CLASS_NAME));
        ClassName cn = rawName == null
            ? new ClassName("", null, "", "", "")
            : processClassName(pyStr(rawName));
        String[] level2 = processSubtopicLevel2(cn.subtopic());
        Object rawSchedule = get(row, header.get(COL_SCHEDULE));
        String[] daySlots = rawSchedule == null ? new String[]{"", "[]"} : processSchedule(pyStr(rawSchedule));
        Object rawRoom = get(row, header.get(COL_ROOM));
        String[] room = rawRoom == null ? new String[]{"", ""} : processRoom(pyStr(rawRoom));

        Schedule s = new Schedule();
        s.setCourseName(trim(cn.name()));
        s.setClassNumber(cn.classNumber());
        s.setLanguage(trim(cn.language()));
        s.setMajor(trim(cn.major()));
        s.setClassGroup(trim(level2[0]));
        s.setSubtopic(trim(level2[1]));
        s.setInstructor(passthrough(get(row, header.get(COL_INSTRUCTOR))));
        s.setDayOfWeek(trim(daySlots[0]));
        s.setPeriods(daySlots[1]);
        s.setLocation(trim(room[0]));
        s.setRoomNumber(trim(room[1]));
        s.setWeeks(passthrough(get(row, header.get(COL_WEEKS))));
        s.setCapacity(toInteger(get(row, header.get(COL_CAPACITY))));
        return s;
    }

    // ------------------------------------------------------------------ rules

    static ClassName processClassName(String className) {
        Matcher gdtc = GDTC.matcher(className);
        if (gdtc.lookingAt()) {
            String name = "GDTC " + gdtc.group(1);
            String subtopic = gdtc.group(2) != null && !gdtc.group(2).isEmpty() ? gdtc.group(2) : "Không có";
            Integer classNum = gdtc.group(3) != null ? parseIntOrNull(gdtc.group(3)) : null;
            return new ClassName(pyStrip(name), classNum, VIETNAMESE, "", subtopic);
        }

        Matcher m = MAJOR.matcher(className);
        String major = m.find() && VALID_MAJORS.contains(m.group(1)) ? m.group(1) : "";

        // Python: int(x.lstrip("-0")) crashed the import on "(0)", "(-)", "(1-2)"; those give no number
        Matcher num = CLASS_NUMBER.matcher(className);
        Integer classNumber = null;
        if (num.find()) {
            String digits = num.group(1).replaceFirst("^[-0]+", "");
            classNumber = parseIntOrNull(digits);
        }

        String language = className.contains("_TA") ? ENGLISH : VIETNAMESE;

        Matcher sub = SUBTOPIC.matcher(className);
        String subtopic = sub.find() ? sub.group(1) : "";

        String name = pyStrip(NAME_JUNK.matcher(className).replaceAll(""));
        return new ClassName(name, classNumber, language, major, subtopic);
    }

    /** Splits the subtopic into {class group, subtopic}. */
    static String[] processSubtopicLevel2(String subtopic) {
        if (pyStrip(subtopic).isEmpty()) {
            return new String[]{"", ""};
        }
        String[] parts = subtopic.split("_", -1);
        if (parts.length == 1) {
            String value = pyStrip(parts[0]);
            if (pyIsUpper(value) && value.length() <= 5 && !value.contains(" ")) {
                return new String[]{value, ""};
            }
            return new String[]{"", value};
        }
        String classGroup = pyStrip(parts[0].replace(",", ", "));
        String subtopicPart = pyStrip(parts[1]);
        if (pyIsUpper(subtopicPart) && subtopicPart.length() <= 3) {
            return new String[]{classGroup, ""};
        }
        return new String[]{classGroup, subtopicPart};
    }

    /** {day, periods as Python list text}: "Thứ Hai | Tiết 1->3" → {"Thứ Hai", "[1, 2, 3]"}. */
    static String[] processSchedule(String schedule) {
        schedule = pyStrip(schedule);
        Matcher dayMatch = DAY.matcher(schedule);
        String day = dayMatch.find() ? dayMatch.group(1) : "";
        Matcher periodMatch = PERIODS.matcher(schedule);
        String periods = periodMatch.find() ? periodMatch.group(1) : "";
        List<Integer> list = new ArrayList<>();
        if (!periods.isEmpty()) {
            try {
                for (String part : periods.split(",", -1)) {
                    if (part.contains("->")) {
                        String[] range = part.split("->", -1);
                        if (range.length != 2) {
                            throw new NumberFormatException(part);
                        }
                        int start = Integer.parseInt(range[0]);
                        int end = Integer.parseInt(range[1]);
                        for (int i = start; i <= end; i++) {
                            list.add(i);
                        }
                    } else {
                        list.add(Integer.parseInt(part));
                    }
                }
            } catch (NumberFormatException e) {
                list.clear();
            }
        }
        StringJoiner text = new StringJoiner(", ", "[", "]");
        list.forEach(i -> text.add(Integer.toString(i)));
        return new String[]{day, text.toString()};
    }

    /** {area, room number}: "K.A107" → {"K", "A107"}; unscheduled rooms keep their text as area. */
    static String[] processRoom(String room) {
        room = pyStrip(room);
        if (room.isEmpty()) {
            return new String[]{"", ""};
        }
        if (INVALID_ROOM.contains(room)) {
            return new String[]{room, ""};
        }
        Matcher m = ROOM.matcher(room);
        if (m.lookingAt()) {
            return new String[]{m.group(1), m.group(2)};
        }
        return new String[]{"Khác", room};
    }

    // ------------------------------------------------------------------ values

    /** Column copied as is (Giảng viên, Tuần học): NaN → "". */
    private static String passthrough(Object v) {
        return v == null ? "" : trim(pyStr(v));
    }

    /** pandas {@code to_numeric(errors="coerce")} as an integer; anything else → null. */
    static Integer toInteger(Object v) {
        if (v instanceof Long l) {
            return l.intValue();
        }
        if (v instanceof Double d) {
            return d == Math.rint(d) && !d.isInfinite() ? (int) (double) d : null;
        }
        if (v instanceof String s) {
            String t = pyStrip(s);
            if (!t.matches("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?")) {
                return null;
            }
            return toInteger(Double.parseDouble(t));
        }
        return null;
    }

    private static Integer parseIntOrNull(String digits) {
        try {
            return digits.isEmpty() ? null : Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The service used to read the script's CSV back with trimming: keep that behaviour. */
    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
