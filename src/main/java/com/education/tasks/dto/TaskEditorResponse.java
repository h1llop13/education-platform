package com.education.tasks.dto;

import com.education.tasks.entity.TaskType;
import com.education.tasks.practice.Practice;

import java.util.List;

public record TaskEditorResponse(
        TaskType taskType,
        String conditionText,
        String correctAnswer,
        List<String> options,
        boolean hasAttempts,
        Practice practice
) {
}
