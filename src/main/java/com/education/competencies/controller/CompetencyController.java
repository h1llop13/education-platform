package com.education.competencies.controller;

import com.education.competencies.dto.CompetencyResponse;
import com.education.competencies.service.CompetencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/competencies")
@RequiredArgsConstructor
public class CompetencyController {

    private final CompetencyService competencyService;

    @GetMapping
    public ResponseEntity<List<CompetencyResponse>> getCatalog() {
        return ResponseEntity.ok(competencyService.getCatalog());
    }
}
