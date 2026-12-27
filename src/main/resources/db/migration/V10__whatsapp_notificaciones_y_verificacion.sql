-- WhatsApp (YCloud): verificacion de telefono y outbox de notificaciones/recordatorios.
-- Agrega a cliente las marcas de telefono verificado y opt-out de mensajes, crea
-- codigo_whatsapp (OTP hasheado con HMAC-SHA256), notificacion (outbox de avisos) y
-- evento_whatsapp (idempotencia de webhooks). No crea CHECK sobre proposito/tipo/estado
-- para facilitar nuevos valores en fases posteriores; las reglas viven en el backend.
-- Las fechas se guardan en UTC como DATETIME(6), igual que el resto del esquema.

ALTER TABLE cliente
    ADD COLUMN telefono_verificado_en DATETIME(6) NULL AFTER acepta_datos_en,
    ADD COLUMN opt_out_mensajes_en DATETIME(6) NULL AFTER telefono_verificado_en;

CREATE TABLE codigo_whatsapp (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    cliente_id BIGINT NULL,
    telefono_e164 VARCHAR(20) NOT NULL,
    proposito VARCHAR(30) NOT NULL,
    codigo_hash VARCHAR(64) NOT NULL,
    expira_en DATETIME(6) NOT NULL,
    intentos INT NOT NULL DEFAULT 0,
    max_intentos INT NOT NULL DEFAULT 5,
    consumido_en DATETIME(6) NULL,
    ultimo_envio_en DATETIME(6) NULL,
    creado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_codigo_whatsapp_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_codigo_whatsapp_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id) ON DELETE RESTRICT,
    INDEX idx_codigo_whatsapp_busqueda (negocio_id, telefono_e164, proposito, creado_en)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE notificacion (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    cita_id BIGINT NULL,
    cliente_id BIGINT NOT NULL,
    tipo VARCHAR(30) NOT NULL,
    plantilla VARCHAR(80) NOT NULL,
    idioma VARCHAR(10) NOT NULL,
    telefono_e164 VARCHAR(20) NOT NULL,
    datos_json TEXT NOT NULL,
    programado_para DATETIME(6) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    intentos INT NOT NULL DEFAULT 0,
    proveedor VARCHAR(20) NOT NULL,
    proveedor_message_id VARCHAR(100) NULL,
    wamid VARCHAR(100) NULL,
    enviado_en DATETIME(6) NULL,
    error VARCHAR(500) NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_notificacion_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT fk_notificacion_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_notificacion_cita FOREIGN KEY (cita_id) REFERENCES cita (id) ON DELETE RESTRICT,
    CONSTRAINT fk_notificacion_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id) ON DELETE RESTRICT,
    INDEX idx_notificacion_estado_programado (estado, programado_para),
    INDEX idx_notificacion_cita (cita_id),
    INDEX idx_notificacion_cliente (cliente_id),
    INDEX idx_notificacion_proveedor_message_id (proveedor_message_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE evento_whatsapp (
    id BIGINT NOT NULL AUTO_INCREMENT,
    evento_id VARCHAR(100) NOT NULL,
    tipo VARCHAR(80) NOT NULL,
    recibido_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_evento_whatsapp_evento_id UNIQUE (evento_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
