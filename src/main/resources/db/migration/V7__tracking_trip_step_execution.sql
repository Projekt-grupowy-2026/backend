CREATE TABLE trip_step_execution (
    id                UUID        NOT NULL,
    trip_execution_id UUID        NOT NULL,
    route_step_id     UUID        NOT NULL,
    status            TEXT        NOT NULL,
    started_at        TIMESTAMPTZ,
    completed_at      TIMESTAMPTZ,
    CONSTRAINT pk_trip_step_execution PRIMARY KEY (id),
    CONSTRAINT fk_trip_step_execution_trip_execution FOREIGN KEY (trip_execution_id)
        REFERENCES trip_execution (id) ON DELETE CASCADE,
    CONSTRAINT fk_trip_step_execution_route_step FOREIGN KEY (route_step_id)
        REFERENCES route_step (id),
    CONSTRAINT ck_trip_step_execution_status CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT uq_trip_step_execution_trip_step UNIQUE (trip_execution_id, route_step_id)
);

CREATE INDEX idx_trip_step_execution_route_step_id
    ON trip_step_execution (route_step_id);

CREATE UNIQUE INDEX uq_trip_step_execution_active_step
    ON trip_step_execution (trip_execution_id)
    WHERE status = 'IN_PROGRESS';

INSERT INTO trip_step_execution (id, trip_execution_id, route_step_id, status, started_at, completed_at)
SELECT gen_random_uuid(),
       te.id,
       rs.id,
       CASE WHEN te.status = 'COMPLETED' THEN 'COMPLETED' ELSE 'PLANNED' END,
       CASE WHEN te.status = 'COMPLETED' THEN te.started_at ELSE NULL END,
       CASE WHEN te.status = 'COMPLETED' THEN te.completed_at ELSE NULL END
FROM trip_execution te
JOIN route_assignment ra ON ra.id = te.route_assignment_id
JOIN route_step rs ON rs.route_plan_id = ra.route_plan_id;
