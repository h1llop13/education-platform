package com.education.tasks.practice;

import com.education.common.exception.BusinessException;
import com.education.courses.service.CourseAccessService;
import com.education.tasks.entity.*;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.tasks.repository.TaskRepository;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PracticeService {
    private final TaskRepository tasks;
    private final TaskAttemptRepository attempts;
    private final CourseAccessService access;
    private final UserRepository users;

    public record Snapshot(Practice definition, String question) {}
    public record Entry(Long id, String author, String source, String verdict, LocalDateTime time) {}

    @Transactional(readOnly = true)
    public Snapshot read(Long id, CustomUserDetails user) {
        Task task = checked(id, user, false);
        return new Snapshot(task.getPractice(), task.getConditionText());
    }

    @Transactional(readOnly = true)
    public List<Entry> history(Long id, CustomUserDetails user) {
        checked(id, user, false);
        var history = "STUDENT".equals(user.getRole())
                ? attempts.findTop10ByTask_IdAndUser_IdOrderByIdDesc(id, user.getId())
                : attempts.findTop30ByTask_IdOrderByIdDesc(id);
        return history.stream().map(a -> new Entry(a.getId(), a.getUser().getFullName(),
                a.getStudentAnswer(), a.getCodeVerdict(), a.getAttemptedAt())).toList();
    }

    // The runner works outside transactions. Recheck access and task contents before returning any result.
    private User currentAccount(CustomUserDetails user) {
        var account = users.findById(user.getId()).orElseThrow(() -> denied());
        if (!Boolean.TRUE.equals(account.getIsActive()) || !account.getRole().name().equals(user.getRole())) throw denied();
        return account;
    }

    private Task unchanged(Long id, CustomUserDetails user, Snapshot snapshot, boolean lock) {
        var task = checked(id, user, lock);
        if (!Objects.equals(snapshot, new Snapshot(task.getPractice(), task.getConditionText()))) {
            throw new BusinessException("TASK_CHANGED", "Задание изменилось. Обновите урок и проверьте решение снова.");
        }
        return task;
    }

    @Transactional(readOnly = true)
    public void verifyTrial(Long id, CustomUserDetails user, Snapshot snapshot) {
        currentAccount(user);
        unchanged(id, user, snapshot, false);
    }

    @Transactional
    public PracticeRunner.Result finish(Long id, CustomUserDetails user, Snapshot snapshot, String source,
                                        boolean full, PracticeRunner.Result result) {
        var account = currentAccount(user);
        boolean submit = full && "STUDENT".equals(user.getRole());
        var task = unchanged(id, user, snapshot, submit);
        if (submit) {
            attempts.save(TaskAttempt.builder().task(task).user(account).studentAnswer(source)
                    .codeVerdict(result.verdict()).status("ACCEPTED".equals(result.verdict())
                            ? AttemptStatus.CORRECT : AttemptStatus.INCORRECT).build());
        }
        return new PracticeRunner.Result(result.verdict(), result.examples(), submit);
    }

    private Task checked(Long id, CustomUserDetails user, boolean lock) {
        Task task = (lock ? tasks.findForUpdateById(id) : tasks.findById(id))
                .orElseThrow(() -> new BusinessException("TASK_NOT_FOUND", "Задание не найдено"));
        var lesson = task.getLesson();
        var course = lesson.getCourse();
        if ("STUDENT".equals(user.getRole())) {
            access.checkAccess(course.getId(), user);
            if (!Boolean.TRUE.equals(lesson.getIsPublished()) ||
                    course.getStatus() != com.education.courses.entity.CourseStatus.PUBLISHED) throw denied();
        } else {
            access.checkEditAccess(course.getId(), user);
        }
        if (task.getTaskType() != TaskType.METHOD || task.getPractice() == null) throw denied();
        return task;
    }

    private BusinessException denied() {
        return new BusinessException("ACCESS_DENIED", "Эта практика недоступна");
    }
}
