-- Modo TV ligero: la TV no carga el video de YouTube automaticamente ni efectos pesados.
-- Apagado por defecto; el dueno lo activa o desactiva desde /admin/pantallas y la TV lo
-- recoge en el siguiente sondeo sin volver a vincularse.
ALTER TABLE pantalla
    ADD COLUMN modo_ligero BOOLEAN NOT NULL DEFAULT FALSE AFTER activa;
