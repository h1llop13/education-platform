package com.education.tasks.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.BlockType;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.repository.LessonBlockRepository;
import com.education.courses.repository.LessonRepository;
import com.education.courses.service.CourseAccessService;
import com.education.tasks.dto.TaskAttemptRequest;
import com.education.tasks.dto.TaskAttemptResponse;
import com.education.tasks.dto.TaskCreateRequest;
import com.education.tasks.dto.TaskResponse;
import com.education.tasks.entity.AttemptStatus;
import com.education.tasks.entity.Task;
import com.education.tasks.entity.TaskAttempt;
import com.education.tasks.entity.TaskType;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.tasks.repository.TaskRepository;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskRepository taskRepository;
    private final TaskAttemptRepository taskAttemptRepository;
    private final LessonRepository lessonRepository;
    private final LessonBlockRepository lessonBlockRepository;
    private final UserRepository userRepository;
    private final CourseAccessService courseAccessService;

    @Transactional
    public TaskResponse createTask(Long lessonId, TaskCreateRequest request, CustomUserDetails userDetails) {
        if ("STUDENT".equals(userDetails.getRole())) {
            throw new BusinessException("FORBIDDEN", "Студенты не могут создавать задания");
        }
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));
        courseAccessService.checkEditAccess(lesson.getCourse().getId(), userDetails);

        LessonBlock lessonBlock = lessonBlockRepository.findById(request.lessonBlockId())
                .orElseThrow(() -> new BusinessException("LESSON_BLOCK_NOT_FOUND", "Блок урока не найден"));
        if (!lessonBlock.getLesson().getId().equals(lessonId) || lessonBlock.getBlockType() != BlockType.TEST) {
            throw new BusinessException("INVALID_TASK_BLOCK", "Задание можно добавить только к тестовому блоку этого урока");
        }

        List<String> options = validateAndNormalizeOptions(request);
        Task task = taskRepository.findByLessonBlockId(lessonBlock.getId()).orElseGet(Task::new);
        task.setLesson(lesson);
        task.setLessonBlock(lessonBlock);
        task.setTaskType(request.taskType());
        task.setConditionText(request.conditionText().trim());
        task.setCorrectAnswer(request.correctAnswer().trim());
        task.setOptions(options);

        return mapToResponse(taskRepository.save(task));
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> getLessonTasks(Long lessonId, CustomUserDetails userDetails) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));
        courseAccessService.checkAccess(lesson.getCourse().getId(), userDetails);

        boolean isAuthorOrAdmin = lesson.getCourse().getAuthor().getId().equals(userDetails.getId())
                || "ADMIN".equals(userDetails.getRole());
        if (!Boolean.TRUE.equals(lesson.getIsPublished()) && !isAuthorOrAdmin) {
            throw new BusinessException("ACCESS_DENIED", "Задания недоступны до публикации урока");
        }

        return taskRepository.findByLessonIdOrderByCreatedAtAsc(lessonId).stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional
    public TaskAttemptResponse submitAttempt(Long taskId, TaskAttemptRequest request, CustomUserDetails userDetails) {
        if (!"STUDENT".equals(userDetails.getRole())) {
            throw new BusinessException("FORBIDDEN", "Только студенты могут отправлять ответы на задания");
        }
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException("TASK_NOT_FOUND", "Задание не найдено"));

        courseAccessService.checkAccess(task.getLesson().getCourse().getId(), userDetails);
        if (!Boolean.TRUE.equals(task.getLesson().getIsPublished())) {
            throw new BusinessException("ACCESS_DENIED", "Задание недоступно до публикации урока");
        }

        AttemptStatus status = checkAnswer(task, request.studentAnswer());

        User user = userRepository.findById(userDetails.getId())
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Пользователь не найден"));

        TaskAttempt attempt = TaskAttempt.builder()
                .task(task)
                .user(user)
                .studentAnswer(request.studentAnswer())
                .status(status)
                .build();

        taskAttemptRepository.save(attempt);
        return new TaskAttemptResponse(attempt.getId(), status);
    }

    private AttemptStatus checkAnswer(Task task, String studentAnswer) {
        String normalizedStudent = normalizeAnswer(studentAnswer);
        String normalizedCorrect = normalizeAnswer(task.getCorrectAnswer());

        return switch (task.getTaskType()) {
            case SINGLE_CHOICE_TEST, SHORT_TEXT ->
                    normalizedStudent.equals(normalizedCorrect) ? AttemptStatus.CORRECT : AttemptStatus.INCORRECT;
        };
    }

    private TaskResponse mapToResponse(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getLesson().getId(),
                task.getLessonBlock() == null ? null : task.getLessonBlock().getId(),
                task.getTaskType(),
                task.getConditionText(),
                task.getOptions(),
                task.getCreatedAt()
        );
    }

    private List<String> validateAndNormalizeOptions(TaskCreateRequest request) {
        List<String> options = request.options() == null ? List.of() : request.options().stream()
                .map(String::trim)
                .filter(option -> !option.isEmpty())
                .toList();

        if (request.taskType() == TaskType.SINGLE_CHOICE_TEST) {
            if (options.size() < 2) {
                throw new BusinessException("INVALID_TASK_OPTIONS", "Для теста с выбором нужно минимум два варианта ответа");
            }
            boolean containsCorrectAnswer = options.stream()
                    .map(this::normalizeAnswer)
                    .anyMatch(option -> option.equals(normalizeAnswer(request.correctAnswer())));
            if (!containsCorrectAnswer) {
                throw new BusinessException("INVALID_TASK_OPTIONS", "Правильный ответ должен совпадать с одним из вариантов");
            }
        }
        return options;
    }

    private String normalizeAnswer(String answer) {
        return answer.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
