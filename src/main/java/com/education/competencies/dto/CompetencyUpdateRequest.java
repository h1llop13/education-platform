package com.education.competencies.dto;

import com.education.competencies.entity.CompetencyType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CompetencyUpdateRequest(
        @NotBlank(message = "Код компетенции обязателен")
        @Size(max = 50, message = "Код компетенции не должен превышать 50 символов")
        String code,

        @NotBlank(message = "Название компетенции обязательно")
        @Size(max = 255, message = "Название компетенции не должно превышать 255 символов")
        String name,

        @Size(max = 5000, message = "Описание компетенции не должно превышать 5000 символов")
        String description,

        @NotNull(message = "Тип компетенции обязателен")
        CompetencyType type,

        @Size(max = 255, message = "Источник или версия не должны превышать 255 символов")
        String sourceVersion
) {
}
