ALTER TABLE tasks
    ADD COLUMN lesson_block_id BIGINT REFERENCES lesson_blocks(id) ON DELETE CASCADE,
    ADD COLUMN options JSONB NOT NULL DEFAULT '[]'::jsonb;

CREATE UNIQUE INDEX uq_tasks_lesson_block_id
    ON tasks(lesson_block_id)
    WHERE lesson_block_id IS NOT NULL;
