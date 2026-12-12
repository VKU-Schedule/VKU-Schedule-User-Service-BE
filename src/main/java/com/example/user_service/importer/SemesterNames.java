package com.example.user_service.importer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tên học kỳ hiển thị. Parser giữ khoá {@code semester_N} (cùng định dạng JSON với parser Python cũ);
 * MySQL và API dùng tên cho người đọc: "Học kỳ N".
 */
public final class SemesterNames {

    private static final Pattern KEY = Pattern.compile("semester_(\\d+)");
    private static final Pattern DISPLAY = Pattern.compile("Học kỳ (\\d+)");
    public static final String UNKNOWN_KEY = "semester_unknown";
    public static final String UNKNOWN_DISPLAY = "Học kỳ không xác định";

    private SemesterNames() {
    }

    /** {@code semester_1} → "Học kỳ 1"; giá trị khác giữ nguyên. */
    public static String displayName(String key) {
        if (key == null) {
            return null;
        }
        if (UNKNOWN_KEY.equals(key)) {
            return UNKNOWN_DISPLAY;
        }
        Matcher m = KEY.matcher(key);
        return m.matches() ? "Học kỳ " + Integer.parseInt(m.group(1)) : key;
    }

    /** "Học kỳ 1" → {@code semester_1} (khoá cũ còn trong dữ liệu đã lưu trước bản sửa); null nếu không có. */
    public static String legacyKey(String displayName) {
        if (displayName == null) {
            return null;
        }
        if (UNKNOWN_DISPLAY.equals(displayName)) {
            return UNKNOWN_KEY;
        }
        Matcher m = DISPLAY.matcher(displayName);
        return m.matches() ? "semester_" + m.group(1) : null;
    }
}
