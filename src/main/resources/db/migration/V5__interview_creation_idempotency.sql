ALTER TABLE interview_session ADD COLUMN creation_request_id VARCHAR(36);
ALTER TABLE interview_session ADD COLUMN creation_hash VARCHAR(64);
CREATE UNIQUE INDEX uq_interview_creation ON interview_session (user_id, creation_request_id);
