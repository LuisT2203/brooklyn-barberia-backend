-- Tajada 6 - Fidelidad y tarjeta web
-- Crea tarjeta_fidelidad (una por negocio) y evento_sello (historial inmutable de sellos),
-- agrega tarjeta_token y tarjeta_codigo a cliente, siembra la configuracion por defecto de
-- los negocios existentes y registra un SELLO_CITA por cada cita ya COMPLETADA.
-- No crea tablas ni columnas de WhatsApp, notificaciones, pantalla ni Wallet.
-- Los token/codigo de los clientes existentes los completa el backfill idempotente de Java
-- (FidelidadBackfillService) al iniciar la aplicacion (tambien crea la configuracion que falte
-- y los SELLO_CITA historicos que falten, por si la migracion se aplica sobre datos previos).

CREATE TABLE tarjeta_fidelidad (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    sellos_requeridos SMALLINT NOT NULL DEFAULT 10,
    premio VARCHAR(160) NOT NULL,
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_tarjeta_fidelidad_negocio UNIQUE (negocio_id),
    CONSTRAINT fk_tarjeta_fidelidad_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT chk_tarjeta_fidelidad_sellos CHECK (sellos_requeridos BETWEEN 2 AND 20)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE evento_sello (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    cliente_id BIGINT NOT NULL,
    cita_id BIGINT NULL,
    tipo VARCHAR(20) NOT NULL,
    delta SMALLINT NOT NULL,
    motivo VARCHAR(200) NULL,
    servicio_id BIGINT NULL,
    barbero_id BIGINT NULL,
    usuario_id BIGINT NULL,
    clave_idempotencia VARCHAR(64) NULL,
    creado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_evento_sello_cita UNIQUE (cita_id),
    CONSTRAINT uk_evento_sello_clave UNIQUE (clave_idempotencia),
    CONSTRAINT fk_evento_sello_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    CONSTRAINT fk_evento_sello_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id) ON DELETE RESTRICT,
    CONSTRAINT fk_evento_sello_cita FOREIGN KEY (cita_id) REFERENCES cita (id) ON DELETE RESTRICT,
    CONSTRAINT fk_evento_sello_servicio FOREIGN KEY (servicio_id) REFERENCES servicio (id) ON DELETE SET NULL,
    CONSTRAINT fk_evento_sello_barbero FOREIGN KEY (barbero_id) REFERENCES barbero (id) ON DELETE SET NULL,
    CONSTRAINT fk_evento_sello_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT chk_evento_sello_tipo CHECK (tipo IN ('SELLO_CITA', 'VISITA_LOCAL', 'AJUSTE', 'CANJE')),
    CONSTRAINT chk_evento_sello_delta CHECK (delta <> 0),
    INDEX idx_evento_sello_cliente (negocio_id, cliente_id, creado_en),
    INDEX idx_evento_sello_tipo (negocio_id, tipo, creado_en)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

ALTER TABLE cliente
    ADD COLUMN tarjeta_token CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER acepta_datos_en,
    ADD COLUMN tarjeta_codigo CHAR(6) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER tarjeta_token,
    ADD CONSTRAINT uk_cliente_tarjeta_token UNIQUE (tarjeta_token),
    ADD CONSTRAINT uk_cliente_tarjeta_codigo UNIQUE (negocio_id, tarjeta_codigo);

-- Configuracion por defecto para los negocios existentes.
INSERT INTO tarjeta_fidelidad (negocio_id, nombre, sellos_requeridos, premio, activa, creado_en, actualizado_en)
SELECT n.id, 'Tarjeta de fidelidad', 10, 'Corte gratis', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM negocio n
WHERE NOT EXISTS (SELECT 1 FROM tarjeta_fidelidad tf WHERE tf.negocio_id = n.id);

-- Backfill de sellos historicos: un SELLO_CITA (+1, usuario NULL = sistema/migracion) por cada
-- cita ya COMPLETADA, usando completado_en / actualizado_en / creado_en como fecha.
INSERT INTO evento_sello (negocio_id, cliente_id, cita_id, tipo, delta, motivo, servicio_id, barbero_id, usuario_id, clave_idempotencia, creado_en)
SELECT c.negocio_id,
       c.cliente_id,
       c.id,
       'SELLO_CITA',
       1,
       NULL,
       c.servicio_id,
       c.barbero_id,
       NULL,
       NULL,
       COALESCE(c.completado_en, c.actualizado_en, c.creado_en)
FROM cita c
WHERE c.estado = 'COMPLETADA'
  AND NOT EXISTS (SELECT 1 FROM evento_sello e WHERE e.cita_id = c.id);
