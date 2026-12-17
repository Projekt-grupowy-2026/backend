CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE participant (
    id               UUID        NOT NULL,
    keycloak_subject TEXT        NOT NULL,
    display_name     TEXT        NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_participant PRIMARY KEY (id),
    CONSTRAINT uq_participant_keycloak_subject UNIQUE (keycloak_subject)
);
