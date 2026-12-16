CREATE TABLE audio_analysis_jobs (
  id                 UUID PRIMARY KEY DEFAULT uuid_generate_v7(),
  media_file_id      UUID NOT NULL REFERENCES files(id) ON DELETE CASCADE,
  content_hash       VARCHAR(64) NOT NULL,
  analysis_version   INT NOT NULL,
  status             VARCHAR(16) NOT NULL,
  retry_count        INT NOT NULL DEFAULT 0,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  started_at         TIMESTAMPTZ,
  completed_at       TIMESTAMPTZ,
  next_attempt_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  lease_owner        UUID,
  lease_until        TIMESTAMPTZ,
  failure_message    TEXT,
  result_json        TEXT,
  CONSTRAINT uq_audio_analysis_content_version UNIQUE (media_file_id, content_hash, analysis_version),
  CONSTRAINT ck_audio_analysis_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_audio_analysis_pending ON audio_analysis_jobs (next_attempt_at, created_at)
  WHERE status = 'PENDING';
CREATE INDEX idx_audio_analysis_expired_lease ON audio_analysis_jobs (lease_until)
  WHERE status = 'PROCESSING';
CREATE INDEX idx_audio_analysis_media ON audio_analysis_jobs (media_file_id, analysis_version, created_at DESC);