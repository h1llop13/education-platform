package com.education.competencies.controller;

import com.education.competencies.dto.CompetencyCreateRequest;
import com.education.competencies.dto.CompetencyResponse;
import com.education.competencies.dto.CompetencyUpdateRequest;
import com.education.competencies.service.CompetencyService;
import com.education.users.security.CustomUserDetails;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/competencies")
@RequiredArgsConstructor
public class AdminCompetencyController {

    private final CompetencyService competencyService;

    @PostMapping
    public ResponseEntity<CompetencyResponse> create(
            @Valid @RequestBody CompetencyCreateRequest request,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return new ResponseEntity<>(competencyService.create(request, userDetails), HttpStatus.CREATED);
    }

    @PutMapping("/{competencyId}")
    public ResponseEntity<CompetencyResponse> update(
            @PathVariable Long competencyId,
            @Valid @RequestBody CompetencyUpdateRequest request,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(competencyService.update(competencyId, request, userDetails));
    }

    @DeleteMapping("/{competencyId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long competencyId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        competencyService.delete(competencyId, userDetails);
        return ResponseEntity.noContent().build();
    }
}
