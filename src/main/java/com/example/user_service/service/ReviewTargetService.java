package com.example.user_service.service;

import com.example.user_service.dto.ReviewTarget;
import com.example.user_service.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.text.Collator;
import java.util.*;

/**
 * Danh sách môn học + giảng viên lấy từ bảng thời khoá biểu {@code schedules}, để tên khớp với dữ liệu
 * xếp lịch (Scheduling Service so thống kê review theo tên môn / giảng viên).
 */
@Service
@RequiredArgsConstructor
public class ReviewTargetService {

    private final ScheduleRepository scheduleRepository;

    public List<ReviewTarget> getReviewTargets() {
        return group(scheduleRepository.findDistinctCourseNameAndInstructor());
    }

    /**
     * Gộp các cặp (courseName, instructor) theo môn: trim, bỏ môn trống, bỏ giảng viên null/trống, bỏ trùng,
     * sắp xếp môn và giảng viên theo thứ tự chữ tiếng Việt. Môn không có giảng viên vẫn có mặt với danh sách rỗng.
     */
    static List<ReviewTarget> group(List<Object[]> rows) {
        Comparator<String> order = vietnameseOrder();
        Map<String, Set<String>> byCourse = new TreeMap<>(order);
        for (Object[] row : rows) {
            String course = clean(row[0]);
            if (course == null) continue;
            Set<String> instructors = byCourse.computeIfAbsent(course, k -> new TreeSet<>(order));
            String instructor = row.length > 1 ? clean(row[1]) : null;
            if (instructor != null) instructors.add(instructor);
        }
        List<ReviewTarget> result = new ArrayList<>(byCourse.size());
        byCourse.forEach((course, instructors) -> result.add(new ReviewTarget(course, List.copyOf(instructors))));
        return result;
    }

    private static String clean(Object value) {
        if (value == null) return null;
        String s = value.toString().trim();
        return s.isEmpty() ? null : s;
    }

    /** Collator tiếng Việt; hoà (khác biệt Collator bỏ qua) thì so chuỗi gốc để không gộp nhầm hai tên khác nhau. */
    private static Comparator<String> vietnameseOrder() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("vi-VN"));
        collator.setStrength(Collator.TERTIARY);
        return ((Comparator<String>) collator::compare).thenComparing(Comparator.naturalOrder());
    }
}
