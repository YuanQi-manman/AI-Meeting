CREATE INDEX idx_question_session ON interview_question(session_id, ordinal);
CREATE INDEX idx_job_running_lease ON interview_job(status, lease_until);
CREATE INDEX idx_bank_tag_diff ON question_bank(tag, difficulty);
ALTER TABLE interview_session ADD COLUMN overall_score INTEGER;
