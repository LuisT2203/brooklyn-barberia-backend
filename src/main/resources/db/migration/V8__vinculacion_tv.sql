-- Vinculacion de la TV por codigo de 6 digitos (solicitud iniciada por la TV, aprobada por el dueno).
-- La TV guarda el token de la solicitud y, al aprobarse, ese mismo token pasa a ser el token del
-- enlace de TV (se persiste solo su SHA-256 en token_hash). El codigo de 6 digitos se guarda
-- hasheado, vence a los 10 minutos y no se vuelve a exponer.
ALTER TABLE pantalla
    ADD COLUMN vinculacion_solicitud_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER token_hash,
    ADD COLUMN vinculacion_codigo_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER vinculacion_solicitud_hash,
    ADD COLUMN vinculacion_expira_en DATETIME(6) NULL AFTER vinculacion_codigo_hash,
    ADD COLUMN vinculacion_aprobada_en DATETIME(6) NULL AFTER vinculacion_expira_en,
    ADD CONSTRAINT uk_pantalla_vinculacion_solicitud UNIQUE (vinculacion_solicitud_hash),
    ADD CONSTRAINT uk_pantalla_vinculacion_codigo UNIQUE (vinculacion_codigo_hash);
