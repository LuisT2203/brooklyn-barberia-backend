-- Tajada 1 — El negocio y el acceso
-- Solo se crean las tablas negocio y usuario_admin.
-- Fechas en UTC (DATETIME(6)); la zona horaria del negocio se guarda en negocio.zona_horaria.

CREATE TABLE negocio (
    id BIGINT NOT NULL AUTO_INCREMENT,
    slug VARCHAR(60) NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    direccion VARCHAR(200) NOT NULL,
    telefono VARCHAR(20) NOT NULL,
    email_contacto VARCHAR(254) NULL,
    instagram_url VARCHAR(500) NULL,
    logo_url VARCHAR(255) NULL,
    color_marca CHAR(7) NOT NULL,
    zona_horaria VARCHAR(50) NOT NULL DEFAULT 'America/Lima',
    moneda CHAR(3) NOT NULL DEFAULT 'PEN',
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_negocio_slug UNIQUE (slug)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE usuario_admin (
    id BIGINT NOT NULL AUTO_INCREMENT,
    negocio_id BIGINT NOT NULL,
    correo VARCHAR(254) NOT NULL,
    contrasena_hash VARCHAR(100) NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    rol VARCHAR(20) NOT NULL DEFAULT 'DUENO',
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    ultimo_acceso_en DATETIME(6) NULL,
    creado_en DATETIME(6) NOT NULL,
    actualizado_en DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_usuario_admin_negocio_correo UNIQUE (negocio_id, correo),
    CONSTRAINT fk_usuario_admin_negocio FOREIGN KEY (negocio_id) REFERENCES negocio (id) ON DELETE RESTRICT,
    INDEX idx_usuario_admin_negocio (negocio_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
