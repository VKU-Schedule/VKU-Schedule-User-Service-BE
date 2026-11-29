package com.example.user_service.service;

import com.example.user_service.entity.Schedule;
import com.example.user_service.repository.ScheduleRepository;
import com.example.user_service.repository.SemesterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleImportServiceTest {

    // Same shape as data-processor /process/classes output
    private static final String CSV = """
        Tên học phần,Lớp,Ngôn ngữ,Chuyên ngành,Lớp theo học,Chủ đề phụ,Giảng viên,Thứ,Tiết,Khu vực,Số phòng,Tuần học,Sỉ số
        An toàn và bảo mật trong E-logistics,1,Tiếng Việt,,,,TS.Đặng Quang Hiển,Thứ Tư,"[6, 7]",K,A111,4->18,65
        Đề án 2,,Tiếng Việt,BA,,1 tín chỉ,ThS.Trần Thị Mỹ Châu,Thứ _,[],Khác,_,10->15,
        """;

    @Mock private PythonScriptService pythonScriptService;
    @Mock private ScheduleRepository scheduleRepository;
    @Mock private SemesterRepository semesterRepository;
    @Mock private ClassSyncService classSyncService;
    @InjectMocks private ScheduleImportService service;

    private final MockMultipartFile file =
        new MockMultipartFile("file", "tkb.xlsx", "application/octet-stream", new byte[]{1, 2, 3});

    @BeforeEach
    void setUp() throws Exception {
        when(pythonScriptService.executeScript(eq("process_classes.py"), anyString(), anyString()))
            .thenAnswer(inv -> {
                Files.writeString(Path.of(inv.getArgument(2, String.class)), CSV, StandardCharsets.UTF_8);
                return CSV;
            });
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void syncsImportedRowsToSchedulingService() throws Exception {
        assertThat(service.importSchedule(file)).isEqualTo(2);

        verify(scheduleRepository).deleteAll();
        ArgumentCaptor<List<Schedule>> captor = ArgumentCaptor.forClass(List.class);
        verify(classSyncService).sync(captor.capture());
        List<Schedule> synced = captor.getValue();
        assertThat(synced).hasSize(2);
        assertThat(synced.get(0).getCourseName()).isEqualTo("An toàn và bảo mật trong E-logistics");
        assertThat(synced.get(0).getDayOfWeek()).isEqualTo("Thứ Tư");
        assertThat(synced.get(0).getPeriods()).isEqualTo("[6, 7]");
        assertThat(synced.get(1).getClassNumber()).isNull();
        assertThat(synced.get(1).getDayOfWeek()).isEqualTo("Thứ _");
    }

    @Test
    void syncFailurePropagatesSoTheImportRollsBack() throws Exception {
        when(classSyncService.sync(anyList())).thenThrow(new IllegalStateException("scheduler down"));
        assertThatThrownBy(() -> service.importSchedule(file)).hasMessageContaining("scheduler down");

        Transactional tx = ScheduleImportService.class
            .getMethod("importSchedule", org.springframework.web.multipart.MultipartFile.class)
            .getAnnotation(Transactional.class);
        assertThat(tx.rollbackFor()).contains(Exception.class);
    }
}
