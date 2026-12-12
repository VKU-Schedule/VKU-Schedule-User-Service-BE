package com.example.user_service.service;

import com.example.user_service.dto.SaveScheduleRequest;
import com.example.user_service.dto.ScheduleDTO;
import com.example.user_service.entity.Semester;
import com.example.user_service.entity.User;
import com.example.user_service.entity.UserSchedule;
import com.example.user_service.importer.SemesterNames;
import com.example.user_service.repository.SemesterRepository;
import com.example.user_service.repository.UserRepository;
import com.example.user_service.repository.UserScheduleRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserScheduleService {

    private final UserScheduleRepository userScheduleRepository;
    private final UserRepository userRepository;
    private final SemesterRepository semesterRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional
    public UserSchedule saveSchedule(long userId, SaveScheduleRequest request) throws JsonProcessingException {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        // Get semester info for display purposes only
        Semester semester = semesterRepository.findById(request.getSemesterId())
            .orElseThrow(() -> new RuntimeException("Semester not found"));

        // Convert schedules list to JSON string
        String scheduleJson = objectMapper.writeValueAsString(request.getSchedules());
        
        // Convert parsedPrompt Map to JSON string
        String parsedPromptJson = request.getParsedPrompt() != null 
            ? objectMapper.writeValueAsString(request.getParsedPrompt())
            : null;

        UserSchedule userSchedule = new UserSchedule();
        userSchedule.setUser(user);
        userSchedule.setSemesterName(semester.getSemesterName());
        userSchedule.setAcademicYear(semester.getAcademicYear().getYearName());
        userSchedule.setSchedule(scheduleJson);
        userSchedule.setPrompt(request.getPrompt());
        userSchedule.setParsedPrompt(parsedPromptJson);

        return userScheduleRepository.save(userSchedule);
    }

    public List<ScheduleDTO> getScheduleAsDTO(UserSchedule userSchedule) throws JsonProcessingException {
        return objectMapper.readValue(
            userSchedule.getSchedule(), 
            objectMapper.getTypeFactory().constructCollectionType(List.class, ScheduleDTO.class)
        );
    }

    public List<UserSchedule> getUserSchedules(long userId, Long semesterId) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        if (semesterId != null) {
            // Get semester info to filter by name
            Semester semester = semesterRepository.findById(semesterId)
                .orElseThrow(() -> new RuntimeException("Semester not found"));
            // Lịch lưu trước bản sửa tên học kỳ còn khoá cũ semester_N trong DB
            List<String> names = new java.util.ArrayList<>(List.of(semester.getSemesterName()));
            String legacy = SemesterNames.legacyKey(semester.getSemesterName());
            if (legacy != null) {
                names.add(legacy);
            }
            return userScheduleRepository.findByUserAndSemesterNameIn(user, names);
        }
        
        return userScheduleRepository.findByUser(user);
    }

    /** Xoá lịch nếu nó thuộc về userId; false nếu không có (hoặc là lịch của người khác). */
    @Transactional
    public boolean deleteSchedule(long userId, Long scheduleId) {
        return userScheduleRepository.findByIdAndUserId(scheduleId, userId)
            .map(schedule -> {
                userScheduleRepository.delete(schedule);
                return true;
            })
            .orElse(false);
    }

    /** Cập nhật lịch nếu nó thuộc về userId; rỗng nếu không có (hoặc là lịch của người khác). */
    @Transactional
    public Optional<UserSchedule> updateSchedule(long userId, Long scheduleId, SaveScheduleRequest request)
            throws JsonProcessingException {
        Optional<UserSchedule> found = userScheduleRepository.findByIdAndUserId(scheduleId, userId);
        if (found.isEmpty()) {
            return found;
        }
        UserSchedule existingSchedule = found.get();

        // Convert schedules list to JSON string
        String scheduleJson = objectMapper.writeValueAsString(request.getSchedules());

        // Convert parsedPrompt Map to JSON string
        String parsedPromptJson = request.getParsedPrompt() != null
            ? objectMapper.writeValueAsString(request.getParsedPrompt())
            : null;

        // Update the schedule data and timestamp
        existingSchedule.setSchedule(scheduleJson);
        existingSchedule.setPrompt(request.getPrompt());
        existingSchedule.setParsedPrompt(parsedPromptJson);
        existingSchedule.setCreatedAt(java.time.LocalDateTime.now()); // Update timestamp

        return Optional.of(userScheduleRepository.save(existingSchedule));
    }
}
