package com.example.user_service.search;

import com.example.user_service.entity.Course;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CourseSearchService {

    static final int SEARCH_LIMIT = 100;
    static final int BATCH_SIZE = 1000;

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private final MeilisearchClient meili;

    public List<CourseDocument> searchByCourseName(String courseName) {
        return meili.search(courseName, List.of("courseName"), SEARCH_LIMIT);
    }

    public List<CourseDocument> searchBySubtopic(String subtopic) {
        return meili.search(subtopic, List.of("subtopic"), SEARCH_LIMIT);
    }

    public List<CourseDocument> searchByText(String searchText) {
        return meili.search(searchText, null, SEARCH_LIMIT);
    }

    /**
     * Thay toàn bộ index bằng danh sách môn vừa import: xoá hết (chờ task) rồi thêm theo lô
     * {@value #BATCH_SIZE}, chờ từng task. Môn trùng {@code courseName|subtopic} (cùng môn ở nhiều lớp)
     * chỉ giữ một bản vì {@code id} suy ra từ hai trường đó.
     *
     * @return số document đã index (sau khi bỏ trùng)
     * @throws MeilisearchException nếu Meilisearch lỗi hoặc task thất bại
     */
    public int replaceAll(Collection<Course> courses) {
        Map<String, CourseDocument> docs = new LinkedHashMap<>();
        for (Course course : courses) {
            CourseDocument doc = toDocument(course.getCourseName(), course.getSubtopic());
            docs.putIfAbsent(doc.getId(), doc);
        }

        clearAllCourses();

        List<CourseDocument> all = new ArrayList<>(docs.values());
        for (int from = 0; from < all.size(); from += BATCH_SIZE) {
            List<CourseDocument> batch = all.subList(from, Math.min(from + BATCH_SIZE, all.size()));
            meili.waitForSuccess(meili.addDocuments(batch));
        }
        return all.size();
    }

    /** Xoá mọi môn và CHỜ task xong, để lô thêm sau đó không bị xoá theo. */
    void clearAllCourses() {
        MeilisearchClient.Task task = meili.waitForTask(meili.deleteAllDocuments().taskUid());
        // Index chưa tồn tại thì cũng là "đã rỗng"
        if (!task.isSucceeded() && !"index_not_found".equals(task.errorCode())) {
            throw new MeilisearchException("Xoá dữ liệu Meilisearch thất bại: " + task.error());
        }
    }

    // ---------- helpers ----------

    /**
     * {@code id} suy ra từ {@code courseName|subtopic} (UUID theo tên), nên cùng một môn luôn có cùng id
     * qua các lần import.
     */
    static CourseDocument toDocument(String rawCourseName, String rawSubtopic) {
        String courseName = rawCourseName != null ? rawCourseName.trim() : "";
        String subtopic = normalizeSubtopic(rawSubtopic);
        return new CourseDocument(
                courseId(courseName, subtopic),
                courseName,
                subtopic,
                buildSearchText(courseName, subtopic));
    }

    /** Subtopic null/trống/"null" → chuỗi rỗng (như trước). */
    static String normalizeSubtopic(String subtopic) {
        if (subtopic == null) {
            return "";
        }
        String s = subtopic.trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    static String courseId(String courseName, String subtopic) {
        return UUID.nameUUIDFromBytes((courseName + "|" + subtopic).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** "courseName subtopic" + bản bỏ dấu (nếu khác), để truy vấn không dấu vẫn khớp. */
    static String buildSearchText(String courseName, String subtopic) {
        String text = subtopic.isEmpty() ? courseName : courseName + " " + subtopic;
        text = text.trim();
        String folded = foldDiacritics(text);
        return folded.equals(text) ? text : text + " " + folded;
    }

    static String foldDiacritics(String s) {
        String noMarks = COMBINING_MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("");
        return Normalizer.normalize(noMarks.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFC);
    }
}
