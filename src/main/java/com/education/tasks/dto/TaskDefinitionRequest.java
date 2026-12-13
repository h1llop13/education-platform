package com.education.tasks.dto;

import com.education.tasks.entity.TaskType;
import com.education.tasks.practice.Practice;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Private editor data; never embed the answer in lesson block content. */
public record TaskDefinitionRequest(
        @NotNull TaskType taskType,
        @NotBlank String conditionText,
        String correctAnswer,
        List<@NotBlank String> options,
        @jakarta.validation.Valid Practice practice
) {
    public TaskDefinitionRequest(TaskType type, String question, String answer, List<String> options) {
        this(type, question, answer, options, null);
    }

    @jakarta.validation.constraints.AssertTrue(message = "Укажите правильный ответ или настройки практики")
    public boolean isDefinitionValid() {
        return taskType == TaskType.METHOD ? practice != null && correctAnswer == null
                : practice == null && correctAnswer != null && !correctAnswer.isBlank();
    }
}
