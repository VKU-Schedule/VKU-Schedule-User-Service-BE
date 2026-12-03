package com.example.user_service.service;

import com.example.user_service.entity.Schedule;
import com.example.user_service.importer.TimetableExcelParser;
import com.example.user_service.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ScheduleImportService {

    private final TimetableExcelParser timetableParser;
    private final ScheduleRepository scheduleRepository;
    private final ClassSyncService classSyncService;

    /**
     * Replaces the MySQL {@code schedules} table with the uploaded timetable, then replaces the
     * Scheduling Service's class collection with the same rows. If the sync fails, the MySQL
     * changes are rolled back so both stores keep the previous timetable.
     */
    @Transactional(rollbackFor = Exception.class)
    public int importSchedule(MultipartFile file) throws Exception {
        List<Schedule> rows;
        try (InputStream in = file.getInputStream()) {
            rows = timetableParser.parse(in);
        }

        scheduleRepository.deleteAll();
        List<Schedule> saved = scheduleRepository.saveAll(rows);

        // Keep the Scheduling Service (MongoDB ly_courses) in sync; throws → rollback
        classSyncService.sync(saved);

        return saved.size();
    }
}
