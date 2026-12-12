package com.example.user_service.importer;

import com.example.user_service.entity.SemesterNameConverter;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SemesterNamesTest {

    @Test
    void turnsCatalogKeysIntoDisplayNames() {
        assertThat(SemesterNames.displayName("semester_1")).isEqualTo("Học kỳ 1");
        assertThat(SemesterNames.displayName("semester_2")).isEqualTo("Học kỳ 2");
        assertThat(SemesterNames.displayName("semester_unknown")).isEqualTo("Học kỳ không xác định");
        assertThat(SemesterNames.displayName("Học kỳ 1")).isEqualTo("Học kỳ 1");
        assertThat(SemesterNames.displayName(null)).isNull();
    }

    @Test
    void findsTheLegacyKeyOfADisplayName() {
        assertThat(SemesterNames.legacyKey("Học kỳ 1")).isEqualTo("semester_1");
        assertThat(SemesterNames.legacyKey("Học kỳ không xác định")).isEqualTo("semester_unknown");
        assertThat(SemesterNames.legacyKey("Học kỳ hè")).isNull();
        assertThat(SemesterNames.legacyKey(null)).isNull();
    }

    @Test
    void converterShowsLegacyRowsWithTheDisplayNameAndWritesUnchanged() {
        var converter = new SemesterNameConverter();
        assertThat(converter.convertToEntityAttribute("semester_1")).isEqualTo("Học kỳ 1");
        assertThat(converter.convertToEntityAttribute("Học kỳ 2")).isEqualTo("Học kỳ 2");
        assertThat(converter.convertToDatabaseColumn("Học kỳ 1")).isEqualTo("Học kỳ 1");
    }
}
