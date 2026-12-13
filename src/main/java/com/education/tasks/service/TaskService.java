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
import com.education.tasks.dto.TaskDefinitionRequest;
import com.education.tasks.dto.TaskEditorResponse;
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
import java.util.Map;
import java.util.HashSet;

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

        return saveBlockTask(lessonBlock, new TaskDefinitionRequest(request.taskType(), request.conditionText(),
                request.correctAnswer(), request.options()));
    }

    @Transactional(readOnly = true)
    public TaskEditorResponse getTaskForEditor(Long blockId, CustomUserDetails userDetails) {
        LessonBlock block = lessonBlockRepository.findById(blockId)
                .orElseThrow(() -> new BusinessException("BLOCK_NOT_FOUND", "Блок не найден"));
        courseAccessService.checkEditAccess(block.getLesson().getCourse().getId(), userDetails);
        if (block.getBlockType() != BlockType.TEST) {
            throw new BusinessException("INVALID_TASK_BLOCK", "У этого блока нет задания");
        }
        return taskRepository.findByLessonBlockId(blockId)
                .map(task -> new TaskEditorResponse(task.getTaskType(), task.getConditionText(),
                        task.getCorrectAnswer(), task.getOptions(),
                        taskAttemptRepository.existsByTask_LessonBlock_Id(blockId), task.getPractice()))
                .orElse(null);
    }

    /** Called only after the caller has checked edit access to the block's course. */
    @Transactional
    public TaskResponse saveBlockTask(LessonBlock block, TaskDefinitionRequest request) {
        if (block.getBlockType() != BlockType.TEST) {
            throw new BusinessException("INVALID_TASK_BLOCK", "Задание можно добавить только к тестовому блоку");
        }
        if (request == null || request.taskType() == null || request.conditionText() == null
                || request.conditionText().isBlank() || !request.isDefinitionValid()) {
            throw new BusinessException("INVALID_TASK", "Укажите тип задания, вопрос и правильный ответ");
        }
        if (request.practice() != null) request.practice().validateCases();
        String answer = request.correctAnswer() == null ? null : request.correctAnswer().trim();
        List<String> options = request.practice() != null ? List.of() : validateAndNormalizeOptions(request);
        Task task = taskRepository.findForUpdateByLessonBlockId(block.getId()).orElseGet(Task::new);
        boolean changed = task.getId() != null && (task.getTaskType() != request.taskType()
                || !task.getConditionText().equals(request.conditionText().trim())
                || !java.util.Objects.equals(task.getCorrectAnswer(), answer)
                || !java.util.Objects.equals(task.getPractice(), request.practice())
                || !task.getOptions().equals(options));
        if (changed && taskAttemptRepository.existsByTask_LessonBlock_Id(block.getId())) {
            throw new BusinessException("TASK_HAS_HISTORY",
                    "У задания есть попытки. Создайте новый блок, чтобы сохранить историю проверки");
        }
        task.setLesson(block.getLesson());
        task.setLessonBlock(block);
        task.setTaskType(request.taskType());
        task.setConditionText(request.conditionText().trim());
        task.setCorrectAnswer(answer);
        task.setPractice(request.practice());
        task.setOptions(options);
        Task saved = taskRepository.save(task);
        // Both the legacy task endpoint and the block editor keep the public representation in sync.
        block.setContent(publicContent(saved));
        return mapToResponse(saved);
    }

    public Map<String, Object> publicContent(Task task) {
        return Map.of("question", task.getConditionText(), "taskType", task.getTaskType().name(),
                "options", task.getOptions());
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
        Task task = taskRepository.findForUpdateById(taskId)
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
        if (task.getTaskType() == TaskType.METHOD) {
            throw new BusinessException("METHOD_REQUIRED", "Отправьте решение через редактор кода");
        }
        String normalizedStudent = normalizeAnswer(studentAnswer);
        String normalizedCorrect = normalizeAnswer(task.getCorrectAnswer());

        return normalizedStudent.equals(normalizedCorrect) ? AttemptStatus.CORRECT : AttemptStatus.INCORRECT;
    }

    private TaskResponse mapToResponse(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getLesson().getId(),
                task.getLessonBlock() == null ? null : task.getLessonBlock().getId(),
                task.getTaskType(),
                task.getConditionText(),
                task.getOptions(),
                task.getCreatedAt(),
                task.getPractice() == null ? null : task.getPractice().publicView()
        );
    }

    private List<String> validateAndNormalizeOptions(TaskDefinitionRequest request) {
        if (request.options() != null && request.options().stream().anyMatch(option -> option == null || option.isBlank())) {
            throw new BusinessException("INVALID_TASK_OPTIONS", "Варианты ответа не должны быть пустыми");
        }
        List<String> options = request.options() == null ? List.of() : request.options().stream()
                .map(String::trim)
                .filter(option -> !option.isEmpty())
                .toList();

        if (request.taskType() == TaskType.SINGLE_CHOICE_TEST) {
            if (options.size() < 2) {
                throw new BusinessException("INVALID_TASK_OPTIONS", "Для теста с выбором нужно минимум два варианта ответа");
            }
            List<String> normalizedOptions = options.stream().map(this::normalizeAnswer).toList();
            if (new HashSet<>(normalizedOptions).size() != options.size()) {
                throw new BusinessException("INVALID_TASK_OPTIONS", "Варианты ответа должны отличаться друг от друга");
            }
            boolean containsCorrectAnswer = options.stream()
                    .map(this::normalizeAnswer)
                    .anyMatch(option -> option.equals(normalizeAnswer(request.correctAnswer())));
            if (!containsCorrectAnswer) {
                throw new BusinessException("INVALID_TASK_OPTIONS", "Правильный ответ должен совпадать с одним из вариантов");
            }
        }
        return request.taskType() == TaskType.SHORT_TEXT ? List.of() : options;
    }

    private String normalizeAnswer(String answer) {
        return answer.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
