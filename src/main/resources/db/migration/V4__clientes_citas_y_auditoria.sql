-- Tajada 4 — Clientes, citas y auditoría
-- Crea cliente, cita y auditoria. La API trabaja en hora local del negocio (America/Lima)
-- y guarda DATETIME(6) en UTC.
-- No crea todavía tarjeta_fidelidad, evento_sello, notificacion, pantalla ni los campos
-- de tarjeta/WhatsApp/gestion_token/retencion_hasta (Tajadas 5–8).

CREATE TABLE cliente (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    telefono_e164 VARCHAR(20) NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    notas TEXT NULL,
    bloqueado_en DATETIME(6) NULL,
    no_show_total SMALLINT NOT NULL DEFAULT 0,
    ultimo_no_show_en DATETIME(6) NULL,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_cliente_negocio_telefono UNIQUE (negocio_id, telefono_e164),
    CONSTRAINT fk_cliente_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT chk_cliente_no_show_total CHECK (no_show_total >= 0),
    INDEX idx_cliente_negocio (negocio_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE cita (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    cliente_id BIGINT NOT NULL,
    barbero_id BIGINT NOT NULL,
    servicio_id BIGINT NOT NULL,
    inicio DATETIME(6) NOT NULL,
    fin DATETIME(6) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    origen VARCHAR(20) NOT NULL,
    servicio_nombre VARCHAR(120) NOT NULL,
    precio DECIMAL(10, 2) NOT NULL,
    duracion_min SMALLINT NOT NULL,
    aviso_no_llega_en DATETIME(6) NULL,
    inicio_atencion_en DATETIME(6) NULL,
    completado_en DATETIME(6) NULL,
    no_show_en DATETIME(6) NULL,
    cancelada_en DATETIME(6) NULL,
    motivo_cancelacion VARCHAR(200) NULL,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_cita_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cita_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cita_barbero FOREIGN KEY (barbero_id) REFERENCES barbero (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cita_servicio FOREIGN KEY (servicio_id) REFERENCES servicio (id) ON DELETE RESTRICT,
    CONSTRAINT chk_cita_rango CHECK (fin > inicio),
    CONSTRAINT chk_cita_estado CHECK (estado IN (
        'PENDIENTE', 'CONFIRMADA', 'EN_ATENCION', 'COMPLETADA', 'NO_ASISTIO', 'CANCELADA', 'EXPIRADA')),
    CONSTRAINT chk_cita_origen CHECK (origen IN ('ADMIN', 'PUBLICA')),
    CONSTRAINT chk_cita_precio CHECK (precio >= 0),
    CONSTRAINT chk_cita_duracion CHECK (duracion_min BETWEEN 5 AND 240),
    INDEX idx_cita_agenda (negocio_id, barbero_id, inicio, fin),
    INDEX idx_cita_negocio_inicio (negocio_id, inicio),
    INDEX idx_cita_cliente_estado (cliente_id, estado)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE auditoria (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    usuario_id BIGINT NULL,
    accion VARCHAR(80) NOT NULL,
    entidad VARCHAR(40) NOT NULL,
    entidad_id BIGINT NULL,
    datos_json JSON NULL,
    creado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_auditoria_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_auditoria_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id) ON DELETE SET NULL,
    INDEX idx_auditoria_entidad (negocio_id, entidad, entidad_id),
    INDEX idx_auditoria_creado (negocio_id, creado_en)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
