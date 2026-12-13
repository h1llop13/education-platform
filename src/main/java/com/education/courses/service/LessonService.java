package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.dto.LessonBlockResponse;
import com.education.courses.dto.LessonCreateRequest;
import com.education.courses.dto.LessonResponse;
import com.education.courses.dto.LessonUpdateRequest;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.users.entity.Role; // <-- ДОБАВЛЕН ИМПОРТ
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.LessonRepository;
import com.education.progress.repository.LessonProgressRepository;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;

// ... (импорты остаются теми же)

@Service
@RequiredArgsConstructor
public class LessonService {

    private final LessonRepository lessonRepository;
    private final CourseRepository courseRepository;
    private final CourseAccessService courseAccessService;
    private final LessonProgressRepository lessonProgressRepository;
    private final TaskAttemptRepository taskAttemptRepository;

    @Transactional
    public LessonResponse createLesson(Long courseId, LessonCreateRequest request, CustomUserDetails userDetails) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

        checkCourseOwnership(course, userDetails);

        Lesson lesson = Lesson.builder()
                .course(course)
                .title(request.getTitle())
                .description(request.getDescription())
                .orderIndex(0)
                .isPublished(false)
                .build();

        List<Lesson> lessons = new ArrayList<>(lessonRepository.findByCourseIdOrderByOrderIndexAsc(courseId));
        lessons.add(position(request.getOrderIndex(), lessons.size() + 1) - 1, lesson);
        resequence(lessons);
        return mapToResponse(lesson, userDetails);
    }

    @Transactional(readOnly = true)
    public List<LessonResponse> getLessonsByCourse(Long courseId, CustomUserDetails userDetails) {
        courseAccessService.checkAccess(courseId, userDetails);

        boolean canViewDraftLessons = isCourseAuthorOrAdmin(courseRepository.getReferenceById(courseId), userDetails);
        return lessonRepository.findByCourseIdOrderByOrderIndexAsc(courseId)
                .stream()
                .filter(lesson -> canViewDraftLessons || Boolean.TRUE.equals(lesson.getIsPublished()))
                .map(lesson -> mapToResponse(lesson, userDetails))
                .toList();
    }

    // ИСПРАВЛЕНО: добавлен параметр userDetails
    @Transactional(readOnly = true)
    public LessonResponse getLesson(Long lessonId, CustomUserDetails userDetails) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));

        courseAccessService.checkAccess(lesson.getCourse().getId(), userDetails);

        if (!Boolean.TRUE.equals(lesson.getIsPublished()) && !isCourseAuthorOrAdmin(lesson.getCourse(), userDetails)) {
            throw new BusinessException("ACCESS_DENIED", "Доступ к уроку запрещён");
        }

        return mapToResponse(lesson, userDetails);
    }

    @Transactional
    public LessonResponse updateLesson(Long lessonId, LessonUpdateRequest request, CustomUserDetails userDetails) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));

        checkCourseOwnership(lesson.getCourse(), userDetails);

        lesson.setTitle(request.getTitle());
        lesson.setDescription(request.getDescription());
        if (request.getIsPublished() != null) {
            lesson.setIsPublished(request.getIsPublished());
        }
        List<Lesson> lessons = new ArrayList<>(lessonRepository.findByCourseIdOrderByOrderIndexAsc(lesson.getCourse().getId()));
        lessons.removeIf(item -> item.getId().equals(lessonId));
        Integer requested = request.getOrderIndex() == null ? lesson.getOrderIndex() : request.getOrderIndex();
        lessons.add(position(requested, lessons.size() + 1) - 1, lesson);
        resequence(lessons);
        return mapToResponse(lesson, userDetails);
    }

    @Transactional
    public void deleteLesson(Long lessonId, CustomUserDetails userDetails) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));

        checkCourseOwnership(lesson.getCourse(), userDetails);

        if (lessonProgressRepository.existsByLessonId(lessonId)
                || taskAttemptRepository.existsByTask_Lesson_Id(lessonId)) {
            throw new BusinessException("LESSON_HAS_HISTORY", "Нельзя удалить урок с историей обучения");
        }
        lessonRepository.delete(lesson);
        lessonRepository.flush();
        List<Lesson> remaining = new ArrayList<>(lessonRepository.findByCourseIdOrderByOrderIndexAsc(lesson.getCourse().getId()));
        remaining.removeIf(item -> item.getId().equals(lessonId));
        resequence(remaining);
    }

    private int position(Integer requested, int maximum) {
        return requested == null ? maximum : Math.max(1, Math.min(requested, maximum));
    }

    private void resequence(List<Lesson> lessons) {
        List<Lesson> persisted = lessons.stream().filter(lesson -> lesson.getId() != null).toList();
        persisted.forEach(lesson -> lesson.setOrderIndex(-Math.toIntExact(lesson.getId())));
        lessonRepository.saveAll(persisted);
        lessonRepository.flush();
        lessons.stream().filter(lesson -> lesson.getId() == null).forEach(lessonRepository::save);
        lessonRepository.flush();
        for (int i = 0; i < lessons.size(); i++) lessons.get(i).setOrderIndex(i + 1);
        lessonRepository.saveAll(lessons);
        lessonRepository.flush();
    }

    private void checkCourseOwnership(Course course, CustomUserDetails userDetails) {
        courseAccessService.checkEditAccess(course.getId(), userDetails);
    }

    private boolean isCourseAuthorOrAdmin(Course course, CustomUserDetails userDetails) {
        return course.getAuthor().getId().equals(userDetails.getId())
                || Role.ADMIN.name().equals(userDetails.getRole());
    }

    private LessonResponse mapToResponse(Lesson lesson, CustomUserDetails userDetails) {
        boolean canViewTaskAnswers = isCourseAuthorOrAdmin(lesson.getCourse(), userDetails);
        List<LessonBlockResponse> blockResponses = lesson.getBlocks() != null
                ? lesson.getBlocks().stream()
                .map(block -> LessonBlockResponse.builder()
                        .id(block.getId())
                        .lessonId(block.getLesson().getId())
                        .blockType(block.getBlockType())
                        .content(sanitizeBlockContent(block.getBlockType(), block.getContent(), canViewTaskAnswers))
                        .orderIndex(block.getOrderIndex())
                        .createdAt(block.getCreatedAt())
                        .updatedAt(block.getUpdatedAt())
                        .build())
                .toList()
                : List.of();

        return LessonResponse.builder()
                .id(lesson.getId())
                .courseId(lesson.getCourse().getId())
                .title(lesson.getTitle())
                .description(lesson.getDescription())
                .orderIndex(lesson.getOrderIndex())
                .isPublished(lesson.getIsPublished())
                .blocks(blockResponses)
                .createdAt(lesson.getCreatedAt())
                .updatedAt(lesson.getUpdatedAt())
                .build();
    }

    private Map<String, Object> sanitizeBlockContent(
            com.education.courses.entity.BlockType blockType,
            Map<String, Object> content,
            boolean canViewTaskAnswers
    ) {
        if (content == null || blockType != com.education.courses.entity.BlockType.TEST || canViewTaskAnswers) {
            return content;
        }
        Map<String, Object> studentContent = new HashMap<>(content);
        studentContent.remove("correctAnswer");
        return studentContent;
    }
}
