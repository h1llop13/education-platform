package com.education.tasks.repository;

import com.education.tasks.entity.TaskAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskAttemptRepository extends JpaRepository<TaskAttempt, Long> {

    boolean existsByTask_IdAndUser_IdAndStatus(Long taskId, Long userId, com.education.tasks.entity.AttemptStatus status);
    java.util.List<TaskAttempt> findTop10ByTask_IdAndUser_IdOrderByIdDesc(Long taskId, Long userId);
    java.util.List<TaskAttempt> findTop30ByTask_IdOrderByIdDesc(Long taskId);

    boolean existsByTask_Lesson_IdAndUser_Id(Long lessonId, Long userId);
    long countByUser_IdAndTask_Lesson_Course_Id(Long userId, Long courseId);
    boolean existsByTask_Lesson_Id(Long lessonId);
    boolean existsByTask_LessonBlock_Id(Long blockId);
}
