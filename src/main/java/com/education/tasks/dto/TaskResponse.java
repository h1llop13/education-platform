package com.education.tasks.dto;

import com.education.tasks.entity.TaskType;

import java.time.LocalDateTime;
import java.util.List;

public record TaskResponse(
        Long id,
        Long lessonId,
        Long lessonBlockId,
        TaskType taskType,
        String conditionText,
        List<String> options,
        LocalDateTime createdAt
) {
}
