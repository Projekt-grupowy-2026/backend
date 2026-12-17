CREATE TABLE trip_execution (
    id                  UUID        NOT NULL,
    route_assignment_id UUID        NOT NULL,
    status              TEXT        NOT NULL,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_trip_execution PRIMARY KEY (id),
    CONSTRAINT fk_trip_execution_route_assignment FOREIGN KEY (route_assignment_id)
        REFERENCES route_assignment (id),
    CONSTRAINT ck_trip_execution_status CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED'))
);

CREATE UNIQUE INDEX uq_trip_execution_active_assignment
    ON trip_execution (route_assignment_id)
    WHERE status <> 'COMPLETED';

CREATE INDEX idx_trip_execution_route_assignment_id
    ON trip_execution (route_assignment_id);

CREATE INDEX idx_trip_execution_status
    ON trip_execution (status);
