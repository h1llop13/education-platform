package com.education.tasks.dto;

import com.education.tasks.entity.TaskType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record TaskCreateRequest(
        @NotNull Long lessonBlockId,
        @NotNull TaskType taskType,
        @NotBlank String conditionText,
        @NotBlank String correctAnswer,
        List<@NotBlank String> options
        ) {
}
