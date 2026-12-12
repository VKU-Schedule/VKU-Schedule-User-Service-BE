package com.example.user_service.entity;

import com.example.user_service.importer.SemesterNames;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Đọc khoá cũ {@code semester_N} (dữ liệu import trước khi sửa) thành "Học kỳ N"; ghi giữ nguyên.
 */
@Converter
public class SemesterNameConverter implements AttributeConverter<String, String> {

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return attribute;
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return SemesterNames.displayName(dbData);
    }
}
