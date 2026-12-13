package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.dto.*;
import com.education.courses.entity.Course;
import com.education.courses.entity.CourseStatus;
import com.education.courses.entity.CourseVisibility;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.entity.BlockType;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.LessonRepository;
import com.education.courses.repository.LessonBlockRepository;
import com.education.tasks.entity.Task;
import com.education.tasks.repository.TaskRepository;
import com.education.files.service.FileService;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CourseService {

    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final CourseAccessService courseAccessService;
    private final LessonRepository lessonRepository;
    private final LessonBlockRepository lessonBlockRepository;
    private final TaskRepository taskRepository;
    private final FileService fileService;
    private static final Pattern FILE_URL = Pattern.compile("^/api/v1/files/(\\d+)/(download|content)$");

    public List<CourseResponse> getPublicCatalog(CustomUserDetails userDetails) {
        List<Course> courses;

        if (userDetails == null) {
            // ИСПРАВЛЕНО: правильное имя метода
            courses = courseRepository.findByStatusAndVisibility(CourseStatus.PUBLISHED, CourseVisibility.PUBLIC);
        } else {
            courses = courseRepository.findAccessibleCourses(userDetails.getId());
        }

        return courses.stream()
                .map(this::mapToResponse)
                .toList();
    }

    public CourseResponse getCourse(Long id, CustomUserDetails userDetails) {
        Course course = courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

        if (userDetails != null) {
            courseAccessService.checkAccess(id, userDetails);
        } else if (course.getVisibility() != CourseVisibility.PUBLIC || course.getStatus() != CourseStatus.PUBLISHED) {
            throw new BusinessException("ACCESS_DENIED", "Доступ к курсу запрещён");
        }

        return mapToResponse(course);
    }

    @Transactional
    public CourseResponse createCourse(CourseCreateRequest request, Long authorId) {
        User author = userRepository.findById(authorId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Пользователь не найден"));

        if (author.getRole() == Role.STUDENT) {
            throw new BusinessException("FORBIDDEN", "Только преподаватели и администраторы могут создавать курсы");
        }

        Course course = Course.builder()
                .title(request.title())
                .description(request.description())
                .coverUrl(request.coverUrl())
                .discipline(request.discipline())
                .status(CourseStatus.DRAFT)
                .visibility(request.visibility() != null ? request.visibility() : CourseVisibility.PUBLIC)
                .author(author)
                .build();

        course = courseRepository.save(course);
        return mapToResponse(course);
    }

    @Transactional
    public CourseResponse updateCourse(Long id, CourseUpdateRequest request, CustomUserDetails userDetails) {
        Course course = courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

        courseAccessService.checkEditAccess(id, userDetails);

        if (request.title() != null) course.setTitle(request.title());
        if (request.description() != null) course.setDescription(request.description());
        if (request.coverUrl() != null) course.setCoverUrl(request.coverUrl());
        if (request.discipline() != null) course.setDiscipline(request.discipline());
        if (request.visibility() != null) course.setVisibility(request.visibility());

        course = courseRepository.save(course);
        return mapToResponse(course);
    }

    @Transactional
    public CourseResponse publishCourse(Long id, CustomUserDetails userDetails) {
        Course course = courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

        courseAccessService.checkEditAccess(id, userDetails);

        course.setStatus(CourseStatus.PUBLISHED);
        course = courseRepository.save(course);
        return mapToResponse(course);
    }

    @Transactional
    public CourseResponse archiveCourse(Long id, CustomUserDetails userDetails) {
        Course course = courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

        courseAccessService.checkEditAccess(id, userDetails);

        course.setStatus(CourseStatus.ARCHIVED);
        course = courseRepository.save(course);
        return mapToResponse(course);
    }

    @Transactional
    public CourseResponse copyCourse(Long id, CustomUserDetails userDetails) {
        if (!"TEACHER".equals(userDetails.getRole()) && !"ADMIN".equals(userDetails.getRole())) {
            throw new BusinessException("FORBIDDEN", "Только преподаватели и администраторы могут копировать курсы");
        }
        Course original = courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

        if (!courseAccessService.hasAccess(original, userDetails)) {
            throw new BusinessException("ACCESS_DENIED", "Доступ к курсу запрещён");
        }

        if (taskRepository.existsByLesson_Course_IdAndTaskType(id, com.education.tasks.entity.TaskType.METHOD)) {
            courseAccessService.checkEditAccess(id, userDetails);
        }

        User newAuthor = userRepository.findById(userDetails.getId())
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Пользователь не найден"));

        Course copy = Course.builder()
                .title(original.getTitle() + " (Копия)")
                .description(original.getDescription())
                .coverUrl(original.getCoverUrl())
                .discipline(original.getDiscipline())
                .status(CourseStatus.DRAFT)
                .visibility(original.getVisibility())
                .author(newAuthor)
                .build();

        copy = courseRepository.save(copy);
        Map<Long, Long> copiedFiles = new HashMap<>();
        for (Lesson sourceLesson : lessonRepository.findByCourseIdOrderByOrderIndexAsc(id)) {
            Lesson lessonCopy = lessonRepository.save(Lesson.builder()
                    .course(copy).title(sourceLesson.getTitle()).description(sourceLesson.getDescription())
                    .orderIndex(sourceLesson.getOrderIndex()).isPublished(sourceLesson.getIsPublished()).build());
            List<LessonBlock> sourceBlocks = lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(sourceLesson.getId());
            int lastOrder = 0;
            for (LessonBlock sourceBlock : sourceBlocks) {
                lastOrder = Math.max(lastOrder, sourceBlock.getOrderIndex());
                LessonBlock blockCopy = lessonBlockRepository.save(LessonBlock.builder()
                        .lesson(lessonCopy).blockType(sourceBlock.getBlockType())
                        .orderIndex(sourceBlock.getOrderIndex())
                        .content(copyContent(sourceBlock.getContent(), original, copy, newAuthor, copiedFiles))
                        .build());
                taskRepository.findByLessonBlockId(sourceBlock.getId()).ifPresent(task ->
                        taskRepository.save(Task.builder().lesson(lessonCopy).lessonBlock(blockCopy)
                                .taskType(task.getTaskType()).conditionText(task.getConditionText())
                                .practice(task.getPractice()).correctAnswer(task.getCorrectAnswer())
                                .options(new ArrayList<>(task.getOptions())).build()));
            }
            for (Task task : taskRepository.findByLessonIdOrderByCreatedAtAsc(sourceLesson.getId())) {
                if (task.getLessonBlock() != null) continue;
                List<String> options = task.getOptions() == null ? List.of() : task.getOptions();
                LessonBlock blockCopy = lessonBlockRepository.save(LessonBlock.builder()
                        .lesson(lessonCopy).blockType(BlockType.TEST).orderIndex(++lastOrder)
                        .content(Map.of("question", task.getConditionText(), "taskType", task.getTaskType().name(),
                                "options", new ArrayList<>(options)))
                        .build());
                taskRepository.save(Task.builder().lesson(lessonCopy).lessonBlock(blockCopy)
                        .taskType(task.getTaskType()).conditionText(task.getConditionText())
                        .practice(task.getPractice()).correctAnswer(task.getCorrectAnswer()).options(new ArrayList<>(options)).build());
            }
        }
        return mapToResponse(copy);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> copyContent(Map<String, Object> content, Course original, Course copy,
                                             User author, Map<Long, Long> copiedFiles) {
        return (Map<String, Object>) copyValue(content, original, copy, author, copiedFiles);
    }

    private Object copyValue(Object value, Course original, Course copy, User author, Map<Long, Long> copiedFiles) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new HashMap<>();
            map.forEach((key, item) -> result.put((String) key, copyValue(item, original, copy, author, copiedFiles)));
            return result;
        }
        if (value instanceof List<?> list) {
            return list.stream().map(item -> copyValue(item, original, copy, author, copiedFiles)).toList();
        }
        if (value instanceof String text) {
            Matcher matcher = FILE_URL.matcher(text);
            if (matcher.matches()) {
                Long sourceId = Long.valueOf(matcher.group(1));
                Long targetId = copiedFiles.computeIfAbsent(sourceId,
                        fileId -> fileService.copyCourseFile(fileId, original, copy, author));
                return "/api/v1/files/" + targetId + "/" + matcher.group(2);
            }
        }
        return value;
    }

    private CourseResponse mapToResponse(Course course) {
        return new CourseResponse(
                course.getId(),
                course.getTitle(),
                course.getDescription(),
                course.getCoverUrl(),
                course.getDiscipline(),
                course.getStatus(),
                course.getVisibility(),
                course.getAuthor().getId(),        // ИСПРАВЛЕНО: было getFullName()
                course.getAuthor().getFullName(),  // ИСПРАВЛЕНО: было getCreatedAt()
                course.getCreatedAt(),
                course.getUpdatedAt()              // ИСПРАВЛЕНО: добавлено
        );
    }
}
