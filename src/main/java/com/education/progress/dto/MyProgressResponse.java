package com.education.progress.dto;

import java.util.List;

public record MyProgressResponse(List<Long> completedLessonIds) {
}
