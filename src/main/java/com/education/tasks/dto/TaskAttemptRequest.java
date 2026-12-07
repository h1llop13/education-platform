package com.education.tasks.dto;

import jakarta.validation.constraints.NotBlank;

public record TaskAttemptRequest(
        @NotBlank String studentAnswer
) {
}
