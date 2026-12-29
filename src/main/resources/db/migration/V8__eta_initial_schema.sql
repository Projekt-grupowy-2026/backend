CREATE TABLE trip_step_eta (
    trip_execution_id    UUID        NOT NULL,
    route_step_id        UUID        NOT NULL,
    estimated_arrival_at TIMESTAMPTZ,
    delay_minutes        INTEGER,
    delay_status         TEXT        NOT NULL,
    calculated_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_trip_step_eta PRIMARY KEY (trip_execution_id, route_step_id),
    CONSTRAINT fk_trip_step_eta_trip_execution FOREIGN KEY (trip_execution_id)
        REFERENCES trip_execution (id) ON DELETE CASCADE,
    CONSTRAINT fk_trip_step_eta_route_step FOREIGN KEY (route_step_id)
        REFERENCES route_step (id) ON DELETE CASCADE,
    CONSTRAINT ck_trip_step_eta_delay_status CHECK (
        delay_status IN ('ON_TIME', 'DELAYED', 'UNKNOWN', 'NOT_APPLICABLE')),
    CONSTRAINT ck_trip_step_eta_consistency CHECK (
        (delay_status = 'ON_TIME' AND estimated_arrival_at IS NOT NULL AND delay_minutes = 0)
        OR (delay_status = 'DELAYED' AND estimated_arrival_at IS NOT NULL AND delay_minutes > 0)
        OR (delay_status IN ('UNKNOWN', 'NOT_APPLICABLE') AND estimated_arrival_at IS NULL AND delay_minutes IS NULL))
);

CREATE INDEX idx_trip_step_eta_route_step_id
    ON trip_step_eta (route_step_id);
