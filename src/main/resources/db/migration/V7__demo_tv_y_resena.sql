-- Bloque demo (Tajada 7 parcial): pantalla TV simple + URL de resena configurable
--   * pantalla: una fila por negocio (UNIQUE negocio_id), nombre visible, hash SHA-256 del
--     token del enlace de TV (CHAR(64) ascii_bin, NULL si todavia no se genero; nunca se guarda
--     el token plano), URL de YouTube validada/canonicalizada (NULL = sin video) y activa.
--     Sin codigo_emparejamiento, sin heartbeat, sin layout ni SSE (eso queda para la Tajada 8).
--   * negocio.url_resena: link de resena configurable por el dueno (Google Maps u otra URL
--     http/https, NULL = sin resena configurada). Generico para que el dueno pegue el link.
-- No rompe datos existentes: no inserta filas (el panel crea la pantalla por defecto al
-- consultarla) y los negocios existentes quedan con url_resena NULL.

CREATE TABLE pantalla (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    nombre VARCHAR(80) NOT NULL DEFAULT 'TV local',
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    youtube_url VARCHAR(500) NULL,
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_pantalla_negocio UNIQUE (negocio_id),
    CONSTRAINT uk_pantalla_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_pantalla_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

ALTER TABLE negocio
    ADD COLUMN url_resena VARCHAR(500) NULL AFTER instagram_url;
