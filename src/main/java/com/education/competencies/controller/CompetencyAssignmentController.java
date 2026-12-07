package com.education.competencies.controller;

import com.education.competencies.dto.CompetencyResponse;
import com.education.competencies.service.CompetencyService;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CompetencyAssignmentController {

    private final CompetencyService competencyService;

    @GetMapping("/courses/{courseId}/competencies")
    public ResponseEntity<List<CompetencyResponse>> getCourseCompetencies(
            @PathVariable Long courseId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(competencyService.getCourseCompetencies(courseId, userDetails));
    }

    @PostMapping("/courses/{courseId}/competencies/{competencyId}")
    public ResponseEntity<CompetencyResponse> assignToCourse(
            @PathVariable Long courseId,
            @PathVariable Long competencyId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return new ResponseEntity<>(competencyService.assignToCourse(courseId, competencyId, userDetails), HttpStatus.CREATED);
    }

    @DeleteMapping("/courses/{courseId}/competencies/{competencyId}")
    public ResponseEntity<Void> removeFromCourse(
            @PathVariable Long courseId,
            @PathVariable Long competencyId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        competencyService.removeFromCourse(courseId, competencyId, userDetails);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/lessons/{lessonId}/competencies")
    public ResponseEntity<List<CompetencyResponse>> getLessonCompetencies(
            @PathVariable Long lessonId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(competencyService.getLessonCompetencies(lessonId, userDetails));
    }

    @PostMapping("/lessons/{lessonId}/competencies/{competencyId}")
    public ResponseEntity<CompetencyResponse> assignToLesson(
            @PathVariable Long lessonId,
            @PathVariable Long competencyId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return new ResponseEntity<>(competencyService.assignToLesson(lessonId, competencyId, userDetails), HttpStatus.CREATED);
    }

    @DeleteMapping("/lessons/{lessonId}/competencies/{competencyId}")
    public ResponseEntity<Void> removeFromLesson(
            @PathVariable Long lessonId,
            @PathVariable Long competencyId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        competencyService.removeFromLesson(lessonId, competencyId, userDetails);
        return ResponseEntity.noContent().build();
    }
}
