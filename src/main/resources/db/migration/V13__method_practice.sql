ALTER TABLE tasks ADD COLUMN practice jsonb;
ALTER TABLE tasks ALTER COLUMN correct_answer DROP NOT NULL;
ALTER TABLE tasks ADD CONSTRAINT task_definition_shape CHECK (
    (task_type = 'METHOD' AND practice IS NOT NULL AND correct_answer IS NULL)
    OR (task_type <> 'METHOD' AND practice IS NULL AND correct_answer IS NOT NULL)
);
ALTER TABLE task_attempts ADD COLUMN code_verdict varchar(32);
