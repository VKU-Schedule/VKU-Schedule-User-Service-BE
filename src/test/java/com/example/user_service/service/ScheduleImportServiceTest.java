package com.example.user_service.service;

import com.example.user_service.entity.Schedule;
import com.example.user_service.importer.TimetableExcelParser;
import com.example.user_service.repository.ScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleImportServiceTest {

    // Timetable export (CSV form) as the training office provides it
    private static final String CSV = """
        Tên lớp học phần,Giảng viên,Thời khóa biểu,Phòng học,Tuần học,Sỉ số
        An toàn và bảo mật trong E-logistics (1),TS.Đặng Quang Hiển,Thứ Tư | \t\tTiết 6->7,K.A111,4->18,65
        Đề án 2 (BA)_1 tín chỉ,ThS.Trần Thị Mỹ Châu,Thứ _ | Tiết _,_,10->15,
        """;

    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ClassSyncService classSyncService;
    private ScheduleImportService service;

    private final MockMultipartFile file = new MockMultipartFile(
        "file", "tkb.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8));

    @BeforeEach
    void setUp() {
        service = new ScheduleImportService(new TimetableExcelParser(), scheduleRepository, classSyncService);
        when(scheduleRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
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
        assertThat(synced.get(0).getClassNumber()).isEqualTo(1);
        assertThat(synced.get(0).getDayOfWeek()).isEqualTo("Thứ Tư");
        assertThat(synced.get(0).getPeriods()).isEqualTo("[6, 7]");
        assertThat(synced.get(0).getLocation()).isEqualTo("K");
        assertThat(synced.get(0).getRoomNumber()).isEqualTo("A111");
        assertThat(synced.get(0).getCapacity()).isEqualTo(65);
        assertThat(synced.get(1).getCourseName()).isEqualTo("Đề án 2");
        assertThat(synced.get(1).getMajor()).isEqualTo("BA");
        assertThat(synced.get(1).getSubtopic()).isEqualTo("1 tín chỉ");
        assertThat(synced.get(1).getClassNumber()).isNull();
        assertThat(synced.get(1).getDayOfWeek()).isEqualTo("Thứ _");
        assertThat(synced.get(1).getPeriods()).isEqualTo("[]");
        assertThat(synced.get(1).getCapacity()).isNull();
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

    @Test
    void badFileLeavesTheOldTimetable() {
        reset(scheduleRepository);
        MockMultipartFile bad = new MockMultipartFile("file", "x.csv", "text/csv", "a,b\n1,2\n".getBytes());
        assertThatThrownBy(() -> service.importSchedule(bad)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository, classSyncService);
    }
}
