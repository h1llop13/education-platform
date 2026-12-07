CREATE TABLE competencies (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    type VARCHAR(10) NOT NULL,
    source_version VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_competencies_code UNIQUE (code)
);

CREATE TABLE course_competencies (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES courses(id),
    competency_id BIGINT NOT NULL REFERENCES competencies(id),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_course_competencies_course_competency UNIQUE (course_id, competency_id)
);

CREATE INDEX idx_course_competencies_course_id ON course_competencies(course_id);
CREATE INDEX idx_course_competencies_competency_id ON course_competencies(competency_id);

CREATE TABLE lesson_competencies (
    id BIGSERIAL PRIMARY KEY,
    lesson_id BIGINT NOT NULL REFERENCES lessons(id),
    competency_id BIGINT NOT NULL REFERENCES competencies(id),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_lesson_competencies_lesson_competency UNIQUE (lesson_id, competency_id)
);

CREATE INDEX idx_lesson_competencies_lesson_id ON lesson_competencies(lesson_id);
CREATE INDEX idx_lesson_competencies_competency_id ON lesson_competencies(competency_id);
