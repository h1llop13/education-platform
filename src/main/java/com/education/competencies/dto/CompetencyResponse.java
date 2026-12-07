package com.education.competencies.dto;

import com.education.competencies.entity.CompetencyType;

public record CompetencyResponse(
        Long id,
        String code,
        String name,
        String description,
        CompetencyType type,
        String sourceVersion
) {
}
