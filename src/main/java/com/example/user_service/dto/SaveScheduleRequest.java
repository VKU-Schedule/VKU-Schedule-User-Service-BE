package com.example.user_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveScheduleRequest {
    /** Bỏ qua: chủ của lịch là sinh viên đang đăng nhập (X-User-Id). Giữ để FE cũ gửi lên không lỗi. */
    private Long userId;
    private Long semesterId;
    private List<ScheduleDTO> schedules;
    private String prompt;
    private Map<String, Object> parsedPrompt;
}
