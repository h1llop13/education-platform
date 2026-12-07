package com.education.progress.controller;

import com.education.progress.dto.StudentProgressDto;
import com.education.progress.dto.MyProgressResponse;
import com.education.progress.service.ProgressService;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ProgressController {

    private final ProgressService progressService;

    @PostMapping("/lessons/{lessonId}/complete")
    public ResponseEntity<Void> completeLesson(
            @PathVariable Long lessonId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        progressService.completeLesson(lessonId, userDetails);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me/progress")
    public MyProgressResponse getMyProgress(@AuthenticationPrincipal CustomUserDetails userDetails) {
        return progressService.getMyProgress(userDetails);
    }

    @GetMapping("/teacher/courses/{courseId}/students")
    public List<StudentProgressDto> getCourseStudentsProgress(
            @PathVariable Long courseId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return progressService.getCourseStudentsProgress(courseId, userDetails);
    }
}
