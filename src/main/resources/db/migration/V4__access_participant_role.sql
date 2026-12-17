ALTER TABLE participant
    ADD COLUMN role TEXT,
    ADD CONSTRAINT ck_participant_role CHECK (role IN ('DISPATCHER', 'DRIVER', 'CLIENT'));

CREATE INDEX idx_participant_role ON participant (role);
