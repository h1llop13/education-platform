package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.dto.LessonBlockCreateRequest;
import com.education.courses.dto.LessonBlockResponse;
import com.education.courses.dto.LessonBlockUpdateRequest;
import com.education.courses.entity.Course;
import com.education.courses.entity.BlockType;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.repository.LessonBlockRepository;
import com.education.courses.repository.LessonRepository;
import com.education.tasks.repository.TaskRepository;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LessonBlockService {

    private final LessonBlockRepository lessonBlockRepository;
    private final LessonRepository lessonRepository;
    private final TaskRepository taskRepository;
    private final TaskAttemptRepository taskAttemptRepository;

    @Transactional
    public LessonBlockResponse addBlock(Long lessonId, LessonBlockCreateRequest request, CustomUserDetails userDetails) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));

        checkCourseOwnership(lesson.getCourse(), userDetails);

        List<LessonBlock> blocks = new ArrayList<>(lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(lessonId));
        LessonBlock block = LessonBlock.builder()
                .lesson(lesson)
                .blockType(request.getBlockType())
                .content(request.getContent())
                .orderIndex(0)
                .build();

        blocks.add(normalizePosition(request.getOrderIndex(), blocks.size() + 1) - 1, block);
        resequence(blocks);

        return mapToResponse(block);
    }

    @Transactional
    public LessonBlockResponse updateBlock(Long blockId, LessonBlockUpdateRequest request, CustomUserDetails userDetails) {
        LessonBlock block = lessonBlockRepository.findById(blockId)
                .orElseThrow(() -> new BusinessException("BLOCK_NOT_FOUND", "Блок не найден"));

        checkCourseOwnership(block.getLesson().getCourse(), userDetails);

        List<LessonBlock> blocks = new ArrayList<>(
                lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(block.getLesson().getId())
        );
        blocks.removeIf(existingBlock -> existingBlock.getId().equals(blockId));

        if (block.getBlockType() == BlockType.TEST && request.getBlockType() != BlockType.TEST) {
            checkNoAttempts(blockId);
            taskRepository.deleteByLessonBlockId(blockId);
        }

        block.setBlockType(request.getBlockType());
        block.setContent(request.getContent());
        blocks.add(normalizePosition(request.getOrderIndex(), blocks.size() + 1) - 1, block);
        resequence(blocks);

        return mapToResponse(block);
    }

    @Transactional
    public void deleteBlock(Long blockId, CustomUserDetails userDetails) {
        LessonBlock block = lessonBlockRepository.findById(blockId)
                .orElseThrow(() -> new BusinessException("BLOCK_NOT_FOUND", "Блок не найден"));

        checkCourseOwnership(block.getLesson().getCourse(), userDetails);

        checkNoAttempts(blockId);
        lessonBlockRepository.delete(block);
    }

    private void checkNoAttempts(Long blockId) {
        if (taskAttemptRepository.existsByTask_LessonBlock_Id(blockId)) {
            throw new BusinessException("TASK_HAS_HISTORY", "Нельзя удалить задание с сохранёнными попытками");
        }
    }

    private void checkCourseOwnership(Course course, CustomUserDetails userDetails) {
        boolean isAuthor = course.getAuthor().getId().equals(userDetails.getId());
        boolean isAdmin = "ADMIN".equals(userDetails.getRole());

        if (!isAuthor && !isAdmin) {
            throw new BusinessException("FORBIDDEN", "У вас нет прав на изменение этого курса");
        }
    }

    private void resequence(List<LessonBlock> blocks) {
        List<LessonBlock> persistedBlocks = blocks.stream()
                .filter(block -> block.getId() != null)
                .toList();

        persistedBlocks.forEach(block -> block.setOrderIndex(-Math.toIntExact(block.getId())));
        lessonBlockRepository.saveAll(persistedBlocks);
        lessonBlockRepository.flush();

        blocks.stream()
                .filter(block -> block.getId() == null)
                .forEach(lessonBlockRepository::save);
        lessonBlockRepository.flush();

        for (int index = 0; index < blocks.size(); index++) {
            blocks.get(index).setOrderIndex(index + 1);
        }
        lessonBlockRepository.saveAll(blocks);
        lessonBlockRepository.flush();
    }

    private int normalizePosition(Integer requestedPosition, int maximumPosition) {
        return Math.min(Math.max(requestedPosition, 1), maximumPosition);
    }

    private LessonBlockResponse mapToResponse(LessonBlock block) {
        return LessonBlockResponse.builder()
                .id(block.getId())
                .lessonId(block.getLesson().getId())
                .blockType(block.getBlockType())
                .content(block.getContent())
                .orderIndex(block.getOrderIndex())
                .createdAt(block.getCreatedAt())
                .updatedAt(block.getUpdatedAt())
                .build();
    }
}
