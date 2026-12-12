package com.example.user_service.dto;

import java.util.List;

/** Một môn trong thời khoá biểu và các giảng viên dạy môn đó, cho form "Viết đánh giá". */
public record ReviewTarget(String courseName, List<String> instructors) {
}
