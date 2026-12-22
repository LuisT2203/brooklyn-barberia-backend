-- Tajada 3 — Horarios, bloqueos y configuración de agenda
-- Agrega los parámetros de agenda a negocio y crea horario_negocio, horario_barbero y bloqueo.
-- No crea cliente, cita, notificacion ni pantalla.
-- Fechas en UTC (DATETIME(6)); los horarios semanales son TIME locales del negocio.
-- dia_semana sigue el estándar ISO: 1 = lunes ... 7 = domingo.

ALTER TABLE negocio
    ADD COLUMN agenda_publica_activa BOOLEAN NOT NULL DEFAULT TRUE AFTER moneda,
    ADD COLUMN retencion_min SMALLINT NOT NULL DEFAULT 15 AFTER agenda_publica_activa,
    ADD COLUMN granularidad_min SMALLINT NOT NULL DEFAULT 30 AFTER retencion_min,
    ADD COLUMN antelacion_minima_min SMALLINT NOT NULL DEFAULT 60 AFTER granularidad_min,
    ADD COLUMN horizonte_dias SMALLINT NOT NULL DEFAULT 30 AFTER antelacion_minima_min,
    ADD COLUMN ventana_cancelacion_min SMALLINT NOT NULL DEFAULT 120 AFTER horizonte_dias,
    ADD COLUMN max_citas_activas_telefono TINYINT NOT NULL DEFAULT 1 AFTER ventana_cancelacion_min,
    ADD COLUMN umbral_no_shows TINYINT NOT NULL DEFAULT 2 AFTER max_citas_activas_telefono,
    ADD COLUMN resena_cooldown_dias SMALLINT NOT NULL DEFAULT 60 AFTER umbral_no_shows,
    ADD CONSTRAINT chk_negocio_granularidad CHECK (granularidad_min IN (15, 30, 60)),
    ADD CONSTRAINT chk_negocio_retencion CHECK (retencion_min BETWEEN 1 AND 120),
    ADD CONSTRAINT chk_negocio_antelacion CHECK (antelacion_minima_min BETWEEN 0 AND 1440),
    ADD CONSTRAINT chk_negocio_horizonte CHECK (horizonte_dias BETWEEN 1 AND 365),
    ADD CONSTRAINT chk_negocio_ventana_cancelacion CHECK (ventana_cancelacion_min BETWEEN 0 AND 10080),
    ADD CONSTRAINT chk_negocio_max_citas CHECK (max_citas_activas_telefono BETWEEN 1 AND 10),
    ADD CONSTRAINT chk_negocio_umbral_no_shows CHECK (umbral_no_shows BETWEEN 1 AND 20),
    ADD CONSTRAINT chk_negocio_resena_cooldown CHECK (resena_cooldown_dias BETWEEN 0 AND 365);

CREATE TABLE horario_negocio (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    dia_semana TINYINT NOT NULL,
    hora_inicio TIME NOT NULL,
    hora_fin TIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_horario_negocio_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT chk_horario_negocio_dia CHECK (dia_semana BETWEEN 1 AND 7),
    CONSTRAINT chk_horario_negocio_horas CHECK (hora_inicio < hora_fin),
    INDEX idx_horario_negocio_negocio_dia (negocio_id, dia_semana)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE horario_barbero (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    barbero_id BIGINT NOT NULL,
    dia_semana TINYINT NOT NULL,
    hora_inicio TIME NOT NULL,
    hora_fin TIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_horario_barbero_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_horario_barbero_barbero FOREIGN KEY (barbero_id) REFERENCES barbero (id) ON DELETE CASCADE,
    CONSTRAINT chk_horario_barbero_dia CHECK (dia_semana BETWEEN 1 AND 7),
    CONSTRAINT chk_horario_barbero_horas CHECK (hora_inicio < hora_fin),
    INDEX idx_horario_barbero_barbero_dia (barbero_id, dia_semana),
    INDEX idx_horario_barbero_negocio (negocio_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE bloqueo (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    barbero_id BIGINT NULL,
    inicio DATETIME(6) NOT NULL,
    fin DATETIME(6) NOT NULL,
    motivo VARCHAR(200) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_bloqueo_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bloqueo_barbero FOREIGN KEY (barbero_id) REFERENCES barbero (id) ON DELETE CASCADE,
    CONSTRAINT chk_bloqueo_rango CHECK (inicio < fin),
    INDEX idx_bloqueo_negocio_inicio (negocio_id, inicio),
    INDEX idx_bloqueo_barbero_inicio (barbero_id, inicio)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
