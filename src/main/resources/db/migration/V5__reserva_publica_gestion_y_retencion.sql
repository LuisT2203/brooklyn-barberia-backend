-- Tajada 5 — Reserva pública, gestión por token y retención
-- Agrega los campos de la reserva pública sobre las tablas existentes sin tocar datos:
--   * cita.gestion_token: token aleatorio (32 bytes base64url sin padding = 43 caracteres)
--     para el link público de gestión. Se usa ascii_bin porque base64url distingue mayúsculas
--     y minúsculas. Las citas existentes quedan con NULL (MySQL permite varios NULL en UNIQUE).
--   * cita.retencion_hasta: vencimiento de la reserva PENDIENTE (UTC). NULL en citas manuales.
--   * cliente.acepta_datos_en: momento del consentimiento de datos (UTC).
-- No crea todavía tarjeta_fidelidad, evento_sello, notificacion, pantalla ni campos de WhatsApp.

ALTER TABLE cita
    ADD COLUMN gestion_token CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER origen,
    ADD COLUMN retencion_hasta DATETIME(6) NULL AFTER gestion_token,
    ADD CONSTRAINT uk_cita_gestion_token UNIQUE (gestion_token),
    ADD INDEX idx_cita_estado_retencion (estado, retencion_hasta);

ALTER TABLE cliente
    ADD COLUMN acepta_datos_en DATETIME(6) NULL AFTER bloqueado_en;
