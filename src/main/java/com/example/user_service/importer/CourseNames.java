package com.example.user_service.importer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.example.user_service.importer.SheetRows.pyStrip;

/**
 * Course-name cleaning shared by the timetable and the course-catalog imports, so both store the
 * same {@code course_name}: "Tiếng Anh chuyên ngành 1 (IT)" → "Tiếng Anh chuyên ngành 1",
 * "Đề án 1_Phân tích ..." → "Đề án 1" with subtopic "Phân tích ...".
 */
final class CourseNames {

    // Python's re is Unicode-aware (\w, \d, \s) and its '.' only excludes '\n'
    private static final int PY = Pattern.UNICODE_CHARACTER_CLASS | Pattern.UNIX_LINES;
    private static final Pattern NAME_JUNK = Pattern.compile("\\(.*?\\)|_.*", PY);
    private static final Pattern SUBTOPIC = Pattern.compile("_(?!TA)(.+)", PY);

    private CourseNames() {
    }

    /** Drops every {@code (...)} and everything from the first {@code _}, then strips. */
    static String name(String raw) {
        return pyStrip(NAME_JUNK.matcher(raw).replaceAll(""));
    }

    /** Text after the first {@code _} that does not start {@code _TA}; "" when there is none. */
    static String subtopic(String raw) {
        Matcher m = SUBTOPIC.matcher(raw);
        return m.find() ? m.group(1) : "";
    }
}
