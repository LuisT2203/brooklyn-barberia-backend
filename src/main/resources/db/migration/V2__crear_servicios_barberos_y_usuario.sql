-- Tajada 2 — Servicios, barberos y acceso de barberos
-- Crea barbero, servicio, servicio_barbero; renombra usuario_admin -> usuario y
-- agrega el vínculo opcional usuario.barbero_id (un usuario BARBERO por barbero).
-- No crea todavía cliente, cita, horario_* ni bloqueo.
-- Fechas en UTC (DATETIME(6)).

CREATE TABLE barbero (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    foto_url VARCHAR(255) NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    orden INT NOT NULL DEFAULT 0,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_barbero_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    INDEX idx_barbero_negocio (negocio_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE servicio (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    descripcion VARCHAR(500) NULL,
    precio DECIMAL(10, 2) NOT NULL,
    duracion_min SMALLINT NOT NULL,
    categoria VARCHAR(60) NULL,
    imagen_url VARCHAR(255) NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    orden INT NOT NULL DEFAULT 0,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_servicio_negocio_nombre UNIQUE (negocio_id, nombre),
    CONSTRAINT fk_servicio_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT chk_servicio_precio CHECK (precio >= 0),
    CONSTRAINT chk_servicio_duracion CHECK (duracion_min BETWEEN 5 AND 240),
    INDEX idx_servicio_negocio (negocio_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE servicio_barbero (
    servicio_id BIGINT NOT NULL,
    barbero_id BIGINT NOT NULL,
    PRIMARY KEY (servicio_id, barbero_id),
    CONSTRAINT fk_servicio_barbero_servicio FOREIGN KEY (servicio_id) REFERENCES servicio (id) ON DELETE CASCADE,
    CONSTRAINT fk_servicio_barbero_barbero FOREIGN KEY (barbero_id) REFERENCES barbero (id) ON DELETE CASCADE,
    INDEX idx_servicio_barbero_barbero (barbero_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- Renombra la tabla de usuarios del panel sin perder datos (conserva ids, hashes y accesos).
RENAME TABLE usuario_admin TO usuario;

ALTER TABLE usuario
    DROP FOREIGN KEY fk_usuario_admin_negocio,
    DROP INDEX uk_usuario_admin_negocio_correo,
    DROP INDEX idx_usuario_admin_negocio;

ALTER TABLE usuario
    ADD COLUMN barbero_id BIGINT NULL AFTER negocio_id,
    ADD CONSTRAINT uk_usuario_negocio_correo UNIQUE (negocio_id, correo),
    ADD CONSTRAINT fk_usuario_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    ADD INDEX idx_usuario_negocio (negocio_id),
    ADD CONSTRAINT uk_usuario_barbero UNIQUE (barbero_id),
    ADD CONSTRAINT fk_usuario_barbero FOREIGN KEY (barbero_id) REFERENCES barbero (id) ON DELETE RESTRICT;
