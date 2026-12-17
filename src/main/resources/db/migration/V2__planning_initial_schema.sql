CREATE TABLE route_plan (
    id                        UUID                   NOT NULL,
    name                      TEXT                   NOT NULL,
    status                    TEXT                   NOT NULL,
    planned_start_at          TIMESTAMPTZ,
    start_point_name          TEXT                   NOT NULL,
    start_point               GEOGRAPHY(POINT, 4326) NOT NULL,
    planned_end_at            TIMESTAMPTZ,
    end_point_name            TEXT                   NOT NULL,
    end_point                 GEOGRAPHY(POINT, 4326) NOT NULL,
    created_by_participant_id UUID                   NOT NULL,
    created_at                TIMESTAMPTZ            NOT NULL,
    updated_at                TIMESTAMPTZ            NOT NULL,
    CONSTRAINT pk_route_plan PRIMARY KEY (id),
    CONSTRAINT ck_route_plan_status CHECK (status IN ('DRAFT', 'ASSIGNED')),
    CONSTRAINT fk_route_plan_created_by_participant FOREIGN KEY (created_by_participant_id)
        REFERENCES participant (id)
);

CREATE INDEX idx_route_plan_created_by_participant_id ON route_plan (created_by_participant_id);
CREATE INDEX idx_route_plan_created_at ON route_plan (created_at DESC);
CREATE INDEX idx_route_plan_start_point ON route_plan USING GIST (start_point);
CREATE INDEX idx_route_plan_end_point ON route_plan USING GIST (end_point);

CREATE TABLE route_step (
    id            UUID    NOT NULL,
    route_plan_id UUID    NOT NULL,
    sequence_no   INTEGER NOT NULL,
    step_type     TEXT    NOT NULL,
    CONSTRAINT pk_route_step PRIMARY KEY (id),
    CONSTRAINT fk_route_step_route_plan FOREIGN KEY (route_plan_id)
        REFERENCES route_plan (id) ON DELETE CASCADE,
    CONSTRAINT ck_route_step_sequence_no CHECK (sequence_no > 0),
    CONSTRAINT ck_route_step_step_type CHECK (step_type IN ('SEGMENT', 'STOP')),
    CONSTRAINT uq_route_step_id_step_type UNIQUE (id, step_type),
    CONSTRAINT uq_route_step_route_plan_sequence UNIQUE (route_plan_id, sequence_no)
);

CREATE INDEX idx_route_step_route_plan_id ON route_step (route_plan_id);

CREATE TABLE route_segment (
    step_id                  UUID                        NOT NULL,
    step_type                TEXT                        NOT NULL DEFAULT 'SEGMENT',
    path                     GEOGRAPHY(LINESTRING, 4326) NOT NULL,
    planned_distance_m       NUMERIC(12, 2)              NOT NULL,
    planned_duration_seconds INTEGER                     NOT NULL,
    planned_arrival_at       TIMESTAMPTZ,
    CONSTRAINT pk_route_segment PRIMARY KEY (step_id),
    CONSTRAINT ck_route_segment_step_type CHECK (step_type = 'SEGMENT'),
    CONSTRAINT ck_route_segment_planned_distance_m CHECK (planned_distance_m > 0),
    CONSTRAINT ck_route_segment_planned_duration_seconds CHECK (planned_duration_seconds > 0),
    CONSTRAINT fk_route_segment_route_step FOREIGN KEY (step_id, step_type)
        REFERENCES route_step (id, step_type) ON DELETE CASCADE
);

CREATE INDEX idx_route_segment_path ON route_segment USING GIST (path);

CREATE TABLE route_stop (
    step_id                  UUID                   NOT NULL,
    step_type                TEXT                   NOT NULL DEFAULT 'STOP',
    name                     TEXT                   NOT NULL,
    location                 GEOGRAPHY(POINT, 4326) NOT NULL,
    stop_type                TEXT                   NOT NULL,
    planned_start_at         TIMESTAMPTZ,
    planned_duration_seconds INTEGER                NOT NULL,
    CONSTRAINT pk_route_stop PRIMARY KEY (step_id),
    CONSTRAINT ck_route_stop_step_type CHECK (step_type = 'STOP'),
    CONSTRAINT ck_route_stop_stop_type CHECK (stop_type IN ('UNLOADING', 'LOADING', 'DRIVER_BREAK', 'OTHER')),
    CONSTRAINT ck_route_stop_planned_duration_seconds CHECK (planned_duration_seconds >= 0),
    CONSTRAINT fk_route_stop_route_step FOREIGN KEY (step_id, step_type)
        REFERENCES route_step (id, step_type) ON DELETE CASCADE
);

CREATE INDEX idx_route_stop_location ON route_stop USING GIST (location);

CREATE TABLE route_assignment (
    id                    UUID        NOT NULL,
    route_plan_id         UUID        NOT NULL,
    driver_participant_id UUID        NOT NULL,
    assigned_at           TIMESTAMPTZ NOT NULL,
    revoked_at            TIMESTAMPTZ,
    CONSTRAINT pk_route_assignment PRIMARY KEY (id),
    CONSTRAINT fk_route_assignment_route_plan FOREIGN KEY (route_plan_id)
        REFERENCES route_plan (id),
    CONSTRAINT fk_route_assignment_driver_participant FOREIGN KEY (driver_participant_id)
        REFERENCES participant (id)
);

CREATE UNIQUE INDEX uq_route_assignment_active_route_plan
    ON route_assignment (route_plan_id)
    WHERE revoked_at IS NULL;

CREATE INDEX idx_route_assignment_route_plan_id
    ON route_assignment (route_plan_id);

CREATE INDEX idx_route_assignment_driver_participant_id
    ON route_assignment (driver_participant_id);
