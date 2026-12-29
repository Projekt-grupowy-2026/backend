CREATE TABLE vehicle_position (
    id                UUID                   NOT NULL,
    trip_execution_id UUID                   NOT NULL,
    position          GEOGRAPHY(POINT, 4326) NOT NULL,
    speed_kmh         NUMERIC(8, 2)          NOT NULL,
    sharing_state     TEXT                   NOT NULL,
    recorded_at       TIMESTAMPTZ            NOT NULL,
    received_at       TIMESTAMPTZ            NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_vehicle_position PRIMARY KEY (id),
    CONSTRAINT fk_vehicle_position_trip_execution FOREIGN KEY (trip_execution_id)
        REFERENCES trip_execution (id) ON DELETE CASCADE,
    CONSTRAINT ck_vehicle_position_speed_kmh CHECK (speed_kmh >= 0),
    CONSTRAINT ck_vehicle_position_sharing_state CHECK (sharing_state IN ('ENABLED', 'DISABLED'))
);

CREATE INDEX idx_vehicle_position_position
    ON vehicle_position USING GIST (position);

CREATE INDEX idx_vehicle_position_trip_recorded_at
    ON vehicle_position (trip_execution_id, recorded_at DESC, received_at DESC, id DESC);
