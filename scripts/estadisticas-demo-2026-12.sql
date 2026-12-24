-- Datos demo historicos para el modulo de estadisticas de Brooklyn Barberia 2.0
-- Generado el 24/12/2026. NO es una migracion Flyway: se ejecuta manualmente sobre la
-- base de produccion (permiso de demo). Idempotente: clientes/citas usan INSERT IGNORE
-- con ids explicitos seguros (clientes nuevos 31-38, citas 101+), los eventos usan
-- claves demo unicas y los SELLO_CITA se generan solo para citas COMPLETADA sin evento.
-- No modifica las 8 citas existentes del 23/12/2026 ni la fila de pantalla/fidelidad.
SET NAMES utf8mb4;
SET @neg := (SELECT id FROM negocio WHERE slug = 'brooklyn');
SET @admin := (SELECT id FROM usuario WHERE negocio_id = @neg AND rol = 'DUENO' LIMIT 1);

-- Barberos, servicios y clientes existentes (por nombre / telefono, sin hardcodear ids).
SET @b_leo := (SELECT id FROM barbero WHERE negocio_id = @neg AND nombre = 'Leo');
SET @b_dani := (SELECT id FROM barbero WHERE negocio_id = @neg AND nombre = 'Dani');
SET @b_santi := (SELECT id FROM barbero WHERE negocio_id = @neg AND nombre = 'Santi');
SET @s_corte := (SELECT id FROM servicio WHERE negocio_id = @neg AND nombre = 'Corte clásico');
SET @s_combo := (SELECT id FROM servicio WHERE negocio_id = @neg AND nombre = 'Corte + barba');
SET @s_fade := (SELECT id FROM servicio WHERE negocio_id = @neg AND nombre = 'Corte fade');
SET @s_barba := (SELECT id FROM servicio WHERE negocio_id = @neg AND nombre = 'Barba');
SET @s_nino := (SELECT id FROM servicio WHERE negocio_id = @neg AND nombre = 'Corte niño');
SET @s_cejas := (SELECT id FROM servicio WHERE negocio_id = @neg AND nombre = 'Cejas');
SET @c_juan := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000001');
SET @c_mario := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000002');
SET @c_diego := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000003');
SET @c_bruno := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000004');
SET @c_esteban := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000005');
SET @c_carlos := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000006');
SET @c_sofia := (SELECT id FROM cliente WHERE negocio_id = @neg AND telefono_e164 = '+51900000007');

-- Clientes nuevos del demo (ids 31-38, telefonos 900000008..15).
INSERT IGNORE INTO cliente (id, negocio_id, telefono_e164, nombre, acepta_datos_en, creado_en, tarjeta_token, tarjeta_codigo, actualizado_en) VALUES
  (31, @neg, '+51900000008', 'Andrés G.', '2026-10-25 17:00:00', '2026-10-25 17:00:00', 'TKw2ao6eiDbBUXyzGqkUtL431MjFFM8HyUFVNeelmqI', 'WHHCHL', '2026-10-25 17:00:00'),
  (32, @neg, '+51900000009', 'Renzo M.', '2026-10-28 17:00:00', '2026-10-28 17:00:00', 'PRhmvtSkIwUiiDln6BR71F7vgCcC73-hI4V4C-oASK4', '6VYHEU', '2026-10-28 17:00:00'),
  (33, @neg, '+51900000010', 'Jorge L.', '2026-11-29 17:00:00', '2026-11-29 17:00:00', 'fFQ5CP6LYEZjwPVqhaTtVwJMPhuI9De_uku_bKZBxxE', 'P8BELX', '2026-11-29 17:00:00'),
  (34, @neg, '+51900000011', 'Piero C.', '2026-11-30 17:00:00', '2026-11-30 17:00:00', 'OKFWE3AFMb_zSOXWdekL4MyYHGgSMyRROp3LsoTPJxY', 'REEFHG', '2026-11-30 17:00:00'),
  (35, @neg, '+51900000012', 'Mateo A.', '2026-12-01 17:00:00', '2026-12-01 17:00:00', 'vE49BTOLBQe99O809-IYNw4xbGbmw86eoREBs803CQs', 'ZQG8TG', '2026-12-01 17:00:00'),
  (36, @neg, '+51900000013', 'Nicolás R.', '2026-12-02 17:00:00', '2026-12-02 17:00:00', 'A_g27BcrBy9IcgtW9JXDndJoe3RysoWg3Kx3L5XupNo', '2YCQ5V', '2026-12-02 17:00:00'),
  (37, @neg, '+51900000014', 'Fabián T.', '2026-12-03 17:00:00', '2026-12-03 17:00:00', 'mD_GcaRsf8QrQXChChI_3pkucdHyysDR9jMu5BF9fp8', 'C4KL7Y', '2026-12-03 17:00:00'),
  (38, @neg, '+51900000015', 'Gabriel S.', '2026-12-04 17:00:00', '2026-12-04 17:00:00', 'leZ2YirdJoHhleEl9pCp2HKo_5dV4pKkGrAGjRaKqPU', 'YUDQWQ', '2026-12-04 17:00:00');

-- Citas historicas (ids 101+, todas anteriores al 23/12/2026).
INSERT IGNORE INTO cita (id, negocio_id, cliente_id, barbero_id, servicio_id, inicio, fin, estado, origen, retencion_hasta, servicio_nombre, precio, duracion_min, aviso_no_llega_en, inicio_atencion_en, completado_en, no_show_en, cancelada_en, motivo_cancelacion, creado_en, actualizado_en) VALUES
  (101, @neg, @c_mario, @b_leo, @s_combo, '2026-11-03 21:30:00', '2026-11-03 22:20:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-11-03 21:32:00', '2026-11-03 22:22:00', NULL, NULL, NULL, '2026-11-03 21:25:00', '2026-11-03 22:22:00'),
  (102, @neg, 31, @b_santi, @s_cejas, '2026-11-03 23:30:00', '2026-11-03 23:45:00', 'COMPLETADA', 'PUBLICA', NULL, 'Cejas', 10.00, 15, NULL, '2026-11-03 23:33:00', '2026-11-03 23:45:00', NULL, NULL, NULL, '2026-10-31 23:59:00', '2026-11-03 23:45:00'),
  (103, @neg, @c_diego, @b_santi, @s_corte, '2026-11-05 00:30:00', '2026-11-05 01:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-05 00:32:00', '2026-11-05 01:03:00', NULL, NULL, NULL, '2026-11-04 20:00:00', '2026-11-05 01:03:00'),
  (104, @neg, @c_sofia, @b_santi, @s_corte, '2026-11-05 17:30:00', '2026-11-05 18:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-05 17:32:00', '2026-11-05 18:00:00', NULL, NULL, NULL, '2026-11-05 16:02:00', '2026-11-05 18:00:00'),
  (105, @neg, 32, @b_leo, @s_combo, '2026-11-05 21:00:00', '2026-11-05 21:50:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-11-05 21:01:00', '2026-11-05 21:51:00', NULL, NULL, NULL, '2026-11-05 17:17:00', '2026-11-05 21:51:00'),
  (106, @neg, @c_mario, @b_santi, @s_fade, '2026-11-06 16:30:00', '2026-11-06 17:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-06 16:32:00', '2026-11-06 17:10:00', NULL, NULL, NULL, '2026-11-06 12:03:00', '2026-11-06 17:10:00'),
  (107, @neg, 31, @b_santi, @s_cejas, '2026-11-07 22:00:00', '2026-11-07 22:15:00', 'COMPLETADA', 'ADMIN', NULL, 'Cejas', 10.00, 15, NULL, '2026-11-07 22:04:00', '2026-11-07 22:18:00', NULL, NULL, NULL, '2026-11-07 19:34:00', '2026-11-07 22:18:00'),
  (108, @neg, @c_diego, @b_leo, @s_corte, '2026-11-07 22:30:00', '2026-11-07 23:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-07 22:31:00', '2026-11-07 23:01:00', NULL, NULL, NULL, '2026-11-07 21:59:00', '2026-11-07 23:01:00'),
  (109, @neg, @c_sofia, @b_santi, @s_fade, '2026-11-08 18:30:00', '2026-11-08 19:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-08 18:32:00', '2026-11-08 19:12:00', NULL, NULL, NULL, '2026-11-08 17:02:00', '2026-11-08 19:12:00'),
  (110, @neg, 32, @b_santi, @s_nino, '2026-11-10 17:00:00', '2026-11-10 17:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte niño', 20.00, 30, NULL, '2026-11-10 17:03:00', '2026-11-10 17:30:00', NULL, NULL, NULL, '2026-11-10 15:07:00', '2026-11-10 17:30:00'),
  (111, @neg, @c_mario, @b_leo, @s_fade, '2026-11-10 17:30:00', '2026-11-10 18:10:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-10 17:33:00', '2026-11-10 18:11:00', NULL, NULL, NULL, '2026-11-09 12:44:00', '2026-11-10 18:11:00'),
  (112, @neg, @c_diego, @b_leo, @s_corte, '2026-11-11 17:00:00', '2026-11-11 17:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-11 17:01:00', '2026-11-11 17:33:00', NULL, NULL, NULL, '2026-11-11 15:24:00', '2026-11-11 17:33:00'),
  (113, @neg, @c_sofia, @b_santi, @s_barba, '2026-11-12 16:00:00', '2026-11-12 16:25:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-11-12 16:03:00', '2026-11-12 16:27:00', NULL, NULL, NULL, '2026-11-12 13:41:00', '2026-11-12 16:27:00'),
  (114, @neg, 31, @b_leo, @s_barba, '2026-11-12 23:00:00', '2026-11-12 23:25:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-11-12 23:02:00', '2026-11-12 23:28:00', NULL, NULL, NULL, '2026-11-12 19:57:00', '2026-11-12 23:28:00'),
  (115, @neg, 31, @b_leo, @s_corte, '2026-11-13 22:00:00', '2026-11-13 22:30:00', 'EXPIRADA', 'PUBLICA', '2026-11-13 20:15:00', 'Corte clásico', 25.00, 30, NULL, NULL, NULL, NULL, NULL, NULL, '2026-11-13 20:00:00', '2026-11-13 20:15:00'),
  (116, @neg, @c_mario, @b_dani, @s_fade, '2026-11-13 23:00:00', '2026-11-13 23:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-13 23:02:00', '2026-11-13 23:41:00', NULL, NULL, NULL, '2026-11-13 19:58:00', '2026-11-13 23:41:00'),
  (117, @neg, 32, @b_leo, @s_corte, '2026-11-14 21:00:00', '2026-11-14 21:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-14 21:03:00', '2026-11-14 21:33:00', NULL, NULL, NULL, '2026-11-14 16:29:00', '2026-11-14 21:33:00'),
  (118, @neg, @c_diego, @b_santi, @s_fade, '2026-11-14 21:30:00', '2026-11-14 22:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-14 21:31:00', '2026-11-14 22:10:00', NULL, NULL, NULL, '2026-11-14 21:18:00', '2026-11-14 22:10:00'),
  (119, @neg, @c_sofia, @b_leo, @s_corte, '2026-11-15 16:00:00', '2026-11-15 16:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-15 16:01:00', '2026-11-15 16:32:00', NULL, NULL, NULL, '2026-11-13 17:54:00', '2026-11-15 16:32:00'),
  (120, @neg, 31, @b_santi, @s_fade, '2026-11-16 16:30:00', '2026-11-16 17:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-16 16:34:00', '2026-11-16 17:11:00', NULL, NULL, NULL, '2026-11-16 12:06:00', '2026-11-16 17:11:00'),
  (121, @neg, @c_mario, @b_dani, @s_fade, '2026-11-17 15:30:00', '2026-11-17 16:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-11-17 15:33:00', '2026-11-17 16:11:00', NULL, NULL, NULL, '2026-11-17 10:57:00', '2026-11-17 16:11:00'),
  (122, @neg, @c_diego, @b_santi, @s_corte, '2026-11-18 20:30:00', '2026-11-18 21:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-18 20:32:00', '2026-11-18 21:03:00', NULL, NULL, NULL, '2026-11-15 19:44:00', '2026-11-18 21:03:00'),
  (123, @neg, 32, @b_leo, @s_fade, '2026-11-18 21:00:00', '2026-11-18 21:40:00', 'CANCELADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, NULL, NULL, NULL, '2026-11-18 19:45:00', 'Cliente reprogramó para otro día', '2026-11-18 14:45:00', '2026-11-18 19:45:00'),
  (124, @neg, @c_sofia, @b_leo, @s_barba, '2026-11-19 23:00:00', '2026-11-19 23:25:00', 'COMPLETADA', 'PUBLICA', NULL, 'Barba', 20.00, 25, NULL, '2026-11-19 23:01:00', '2026-11-19 23:26:00', NULL, NULL, NULL, '2026-11-19 20:00:00', '2026-11-19 23:26:00'),
  (125, @neg, 32, @b_santi, @s_corte, '2026-11-20 00:30:00', '2026-11-20 01:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-20 00:33:00', '2026-11-20 01:00:00', NULL, NULL, NULL, '2026-11-19 22:24:00', '2026-11-20 01:00:00');
INSERT IGNORE INTO cita (id, negocio_id, cliente_id, barbero_id, servicio_id, inicio, fin, estado, origen, retencion_hasta, servicio_nombre, precio, duracion_min, aviso_no_llega_en, inicio_atencion_en, completado_en, no_show_en, cancelada_en, motivo_cancelacion, creado_en, actualizado_en) VALUES
  (126, @neg, 31, @b_leo, @s_combo, '2026-11-20 22:00:00', '2026-11-20 22:50:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-11-20 22:04:00', '2026-11-20 22:52:00', NULL, NULL, NULL, '2026-11-20 20:41:00', '2026-11-20 22:52:00'),
  (127, @neg, @c_diego, @b_leo, @s_corte, '2026-11-21 17:00:00', '2026-11-21 17:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-21 17:01:00', '2026-11-21 17:30:00', NULL, NULL, NULL, '2026-11-21 12:59:00', '2026-11-21 17:30:00'),
  (128, @neg, @c_mario, @b_dani, @s_combo, '2026-11-21 23:00:00', '2026-11-21 23:50:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-11-21 23:01:00', '2026-11-21 23:51:00', NULL, NULL, NULL, '2026-11-21 19:41:00', '2026-11-21 23:51:00'),
  (129, @neg, @c_sofia, @b_leo, @s_corte, '2026-11-22 19:30:00', '2026-11-22 20:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-22 19:34:00', '2026-11-22 20:01:00', NULL, NULL, NULL, '2026-11-22 01:41:00', '2026-11-22 20:01:00'),
  (130, @neg, @c_diego, @b_santi, @s_barba, '2026-11-24 16:00:00', '2026-11-24 16:25:00', 'NO_ASISTIO', 'ADMIN', NULL, 'Barba', 20.00, 25, '2026-11-24 16:05:00', NULL, NULL, '2026-11-24 16:15:00', NULL, NULL, '2026-11-24 12:38:00', '2026-11-24 16:15:00'),
  (131, @neg, @c_mario, @b_leo, @s_corte, '2026-11-24 16:00:00', '2026-11-24 16:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-24 16:04:00', '2026-11-24 16:31:00', NULL, NULL, NULL, '2026-11-24 15:50:00', '2026-11-24 16:31:00'),
  (132, @neg, 32, @b_dani, @s_corte, '2026-11-24 20:00:00', '2026-11-24 20:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-24 20:02:00', '2026-11-24 20:32:00', NULL, NULL, NULL, '2026-11-24 19:19:00', '2026-11-24 20:32:00'),
  (133, @neg, @c_diego, @b_leo, @s_barba, '2026-11-25 16:30:00', '2026-11-25 16:55:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-11-25 16:34:00', '2026-11-25 16:58:00', NULL, NULL, NULL, '2026-11-25 14:30:00', '2026-11-25 16:58:00'),
  (134, @neg, 31, @b_dani, @s_combo, '2026-11-25 23:00:00', '2026-11-25 23:50:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-11-25 23:02:00', '2026-11-25 23:53:00', NULL, NULL, NULL, '2026-11-25 22:25:00', '2026-11-25 23:53:00'),
  (135, @neg, @c_sofia, @b_dani, @s_barba, '2026-11-26 23:00:00', '2026-11-26 23:25:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-11-26 23:04:00', '2026-11-26 23:28:00', NULL, NULL, NULL, '2026-11-26 19:26:00', '2026-11-26 23:28:00'),
  (136, @neg, 32, @b_dani, @s_nino, '2026-11-27 21:00:00', '2026-11-27 21:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte niño', 20.00, 30, NULL, '2026-11-27 21:01:00', '2026-11-27 21:30:00', NULL, NULL, NULL, '2026-11-27 16:24:00', '2026-11-27 21:30:00'),
  (137, @neg, 31, @b_leo, @s_corte, '2026-11-28 20:30:00', '2026-11-28 21:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-28 20:34:00', '2026-11-28 21:03:00', NULL, NULL, NULL, '2026-11-28 19:48:00', '2026-11-28 21:03:00'),
  (138, @neg, @c_mario, @b_santi, @s_corte, '2026-11-29 00:30:00', '2026-11-29 01:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-11-29 00:33:00', '2026-11-29 01:03:00', NULL, NULL, NULL, '2026-11-28 19:23:00', '2026-11-29 01:03:00'),
  (139, @neg, 33, @b_leo, @s_fade, '2026-12-01 20:30:00', '2026-12-01 21:10:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-01 20:34:00', '2026-12-01 21:13:00', NULL, NULL, NULL, '2026-11-30 14:47:00', '2026-12-01 21:13:00'),
  (140, @neg, @c_sofia, @b_dani, @s_corte, '2026-12-02 16:30:00', '2026-12-02 17:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-02 16:31:00', '2026-12-02 17:02:00', NULL, NULL, NULL, '2026-11-30 02:14:00', '2026-12-02 17:02:00'),
  (141, @neg, 31, @b_leo, @s_nino, '2026-12-02 16:30:00', '2026-12-02 17:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte niño', 20.00, 30, NULL, '2026-12-02 16:34:00', '2026-12-02 17:00:00', NULL, NULL, NULL, '2026-11-29 22:07:00', '2026-12-02 17:00:00'),
  (142, @neg, 34, @b_leo, @s_corte, '2026-12-02 22:00:00', '2026-12-02 22:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-02 22:03:00', '2026-12-02 22:30:00', NULL, NULL, NULL, '2026-12-02 16:36:00', '2026-12-02 22:30:00'),
  (143, @neg, @c_juan, @b_santi, @s_nino, '2026-12-02 23:00:00', '2026-12-02 23:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte niño', 20.00, 30, NULL, '2026-12-02 23:04:00', '2026-12-02 23:30:00', NULL, NULL, NULL, '2026-12-02 21:00:00', '2026-12-02 23:30:00'),
  (144, @neg, 35, @b_leo, @s_combo, '2026-12-03 16:30:00', '2026-12-03 17:20:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-03 16:31:00', '2026-12-03 17:21:00', NULL, NULL, NULL, '2026-12-01 06:08:00', '2026-12-03 17:21:00'),
  (145, @neg, @c_bruno, @b_santi, @s_fade, '2026-12-03 23:00:00', '2026-12-03 23:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-03 23:04:00', '2026-12-03 23:42:00', NULL, NULL, NULL, '2026-12-03 17:33:00', '2026-12-03 23:42:00'),
  (146, @neg, @c_mario, @b_dani, @s_barba, '2026-12-04 00:00:00', '2026-12-04 00:25:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-12-04 00:04:00', '2026-12-04 00:28:00', NULL, NULL, NULL, '2026-12-03 21:43:00', '2026-12-04 00:28:00'),
  (147, @neg, @c_diego, @b_santi, @s_barba, '2026-12-04 15:30:00', '2026-12-04 15:55:00', 'COMPLETADA', 'PUBLICA', NULL, 'Barba', 20.00, 25, NULL, '2026-12-04 15:31:00', '2026-12-04 15:55:00', NULL, NULL, NULL, '2026-12-01 22:44:00', '2026-12-04 15:55:00'),
  (148, @neg, 32, @b_leo, @s_cejas, '2026-12-04 20:30:00', '2026-12-04 20:45:00', 'COMPLETADA', 'ADMIN', NULL, 'Cejas', 10.00, 15, NULL, '2026-12-04 20:32:00', '2026-12-04 20:48:00', NULL, NULL, NULL, '2026-12-04 18:18:00', '2026-12-04 20:48:00'),
  (149, @neg, 33, @b_leo, @s_fade, '2026-12-04 21:00:00', '2026-12-04 21:40:00', 'CANCELADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, NULL, NULL, NULL, '2026-12-04 01:37:00', 'Cliente avisó que no podría asistir', '2026-12-04 00:37:00', '2026-12-04 01:37:00'),
  (150, @neg, 36, @b_dani, @s_combo, '2026-12-04 22:30:00', '2026-12-04 23:20:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-04 22:31:00', '2026-12-04 23:23:00', NULL, NULL, NULL, '2026-12-04 21:53:00', '2026-12-04 23:23:00');
INSERT IGNORE INTO cita (id, negocio_id, cliente_id, barbero_id, servicio_id, inicio, fin, estado, origen, retencion_hasta, servicio_nombre, precio, duracion_min, aviso_no_llega_en, inicio_atencion_en, completado_en, no_show_en, cancelada_en, motivo_cancelacion, creado_en, actualizado_en) VALUES
  (151, @neg, 37, @b_leo, @s_corte, '2026-12-05 16:00:00', '2026-12-05 16:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-05 16:04:00', '2026-12-05 16:30:00', NULL, NULL, NULL, '2026-12-05 12:24:00', '2026-12-05 16:30:00'),
  (152, @neg, @c_bruno, @b_santi, @s_corte, '2026-12-05 23:00:00', '2026-12-05 23:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-05 23:02:00', '2026-12-05 23:32:00', NULL, NULL, NULL, '2026-12-05 18:35:00', '2026-12-05 23:32:00'),
  (153, @neg, @c_esteban, @b_dani, @s_corte, '2026-12-06 00:00:00', '2026-12-06 00:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-06 00:02:00', '2026-12-06 00:30:00', NULL, NULL, NULL, '2026-12-05 18:11:00', '2026-12-06 00:30:00'),
  (154, @neg, @c_carlos, @b_dani, @s_nino, '2026-12-06 15:30:00', '2026-12-06 16:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte niño', 20.00, 30, NULL, '2026-12-06 15:32:00', '2026-12-06 16:01:00', NULL, NULL, NULL, '2026-12-06 10:43:00', '2026-12-06 16:01:00'),
  (155, @neg, 38, @b_leo, @s_corte, '2026-12-06 19:00:00', '2026-12-06 19:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-06 19:02:00', '2026-12-06 19:32:00', NULL, NULL, NULL, '2026-12-05 15:28:00', '2026-12-06 19:32:00'),
  (156, @neg, 33, @b_dani, @s_combo, '2026-12-07 23:30:00', '2026-12-08 00:20:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-07 23:31:00', '2026-12-08 00:22:00', NULL, NULL, NULL, '2026-12-07 19:38:00', '2026-12-08 00:22:00'),
  (157, @neg, @c_sofia, @b_dani, @s_cejas, '2026-12-08 15:00:00', '2026-12-08 15:15:00', 'COMPLETADA', 'PUBLICA', NULL, 'Cejas', 10.00, 15, NULL, '2026-12-08 15:02:00', '2026-12-08 15:16:00', NULL, NULL, NULL, '2026-12-07 16:54:00', '2026-12-08 15:16:00'),
  (158, @neg, @c_esteban, @b_santi, @s_fade, '2026-12-08 17:00:00', '2026-12-08 17:40:00', 'NO_ASISTIO', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, '2026-12-08 17:05:00', NULL, NULL, '2026-12-08 17:15:00', NULL, NULL, '2026-12-08 03:21:00', '2026-12-08 17:15:00'),
  (159, @neg, 34, @b_leo, @s_combo, '2026-12-08 17:30:00', '2026-12-08 18:20:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-08 17:34:00', '2026-12-08 18:23:00', NULL, NULL, NULL, '2026-12-08 15:26:00', '2026-12-08 18:23:00'),
  (160, @neg, 31, @b_dani, @s_fade, '2026-12-09 16:30:00', '2026-12-09 17:10:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-09 16:33:00', '2026-12-09 17:12:00', NULL, NULL, NULL, '2026-12-08 04:39:00', '2026-12-09 17:12:00'),
  (161, @neg, @c_juan, @b_leo, @s_corte, '2026-12-09 17:00:00', '2026-12-09 17:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-09 17:01:00', '2026-12-09 17:32:00', NULL, NULL, NULL, '2026-12-07 15:29:00', '2026-12-09 17:32:00'),
  (162, @neg, 37, @b_santi, @s_corte, '2026-12-09 22:00:00', '2026-12-09 22:30:00', 'CANCELADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, NULL, NULL, NULL, '2026-12-09 12:23:00', 'Reprogramó por motivos personales', '2026-12-09 11:23:00', '2026-12-09 12:23:00'),
  (163, @neg, 35, @b_leo, @s_fade, '2026-12-09 22:30:00', '2026-12-09 23:10:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-09 22:31:00', '2026-12-09 23:10:00', NULL, NULL, NULL, '2026-12-07 07:05:00', '2026-12-09 23:10:00'),
  (164, @neg, @c_bruno, @b_santi, @s_barba, '2026-12-10 20:30:00', '2026-12-10 20:55:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-12-10 20:31:00', '2026-12-10 20:55:00', NULL, NULL, NULL, '2026-12-10 18:03:00', '2026-12-10 20:55:00'),
  (165, @neg, @c_diego, @b_leo, @s_fade, '2026-12-10 21:00:00', '2026-12-10 21:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-10 21:04:00', '2026-12-10 21:40:00', NULL, NULL, NULL, '2026-12-10 17:28:00', '2026-12-10 21:40:00'),
  (166, @neg, 36, @b_leo, @s_corte, '2026-12-11 20:30:00', '2026-12-11 21:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-11 20:34:00', '2026-12-11 21:02:00', NULL, NULL, NULL, '2026-12-11 15:59:00', '2026-12-11 21:02:00'),
  (167, @neg, @c_mario, @b_dani, @s_fade, '2026-12-11 21:30:00', '2026-12-11 22:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-11 21:33:00', '2026-12-11 22:13:00', NULL, NULL, NULL, '2026-12-11 15:53:00', '2026-12-11 22:13:00'),
  (168, @neg, @c_esteban, @b_santi, @s_corte, '2026-12-11 22:00:00', '2026-12-11 22:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-11 22:02:00', '2026-12-11 22:32:00', NULL, NULL, NULL, '2026-12-11 16:47:00', '2026-12-11 22:32:00'),
  (169, @neg, 33, @b_santi, @s_corte, '2026-12-11 23:00:00', '2026-12-11 23:30:00', 'EXPIRADA', 'PUBLICA', '2026-12-11 21:15:00', 'Corte clásico', 25.00, 30, NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-11 21:00:00', '2026-12-11 21:15:00'),
  (170, @neg, 32, @b_santi, @s_fade, '2026-12-12 15:30:00', '2026-12-12 16:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-12 15:31:00', '2026-12-12 16:11:00', NULL, NULL, NULL, '2026-12-12 10:57:00', '2026-12-12 16:11:00'),
  (171, @neg, @c_carlos, @b_dani, @s_nino, '2026-12-12 17:00:00', '2026-12-12 17:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte niño', 20.00, 30, NULL, '2026-12-12 17:01:00', '2026-12-12 17:32:00', NULL, NULL, NULL, '2026-12-12 11:54:00', '2026-12-12 17:32:00'),
  (172, @neg, @c_bruno, @b_leo, @s_cejas, '2026-12-12 21:00:00', '2026-12-12 21:15:00', 'COMPLETADA', 'ADMIN', NULL, 'Cejas', 10.00, 15, NULL, '2026-12-12 21:01:00', '2026-12-12 21:17:00', NULL, NULL, NULL, '2026-12-12 16:36:00', '2026-12-12 21:17:00'),
  (173, @neg, @c_juan, @b_dani, @s_fade, '2026-12-12 23:00:00', '2026-12-12 23:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-12 23:01:00', '2026-12-12 23:43:00', NULL, NULL, NULL, '2026-12-12 17:52:00', '2026-12-12 23:43:00'),
  (174, @neg, 38, @b_santi, @s_combo, '2026-12-12 23:30:00', '2026-12-13 00:20:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-12 23:32:00', '2026-12-13 00:22:00', NULL, NULL, NULL, '2026-12-12 18:36:00', '2026-12-13 00:22:00'),
  (175, @neg, 37, @b_dani, @s_fade, '2026-12-13 17:00:00', '2026-12-13 17:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-13 17:03:00', '2026-12-13 17:43:00', NULL, NULL, NULL, '2026-12-13 13:17:00', '2026-12-13 17:43:00');
INSERT IGNORE INTO cita (id, negocio_id, cliente_id, barbero_id, servicio_id, inicio, fin, estado, origen, retencion_hasta, servicio_nombre, precio, duracion_min, aviso_no_llega_en, inicio_atencion_en, completado_en, no_show_en, cancelada_en, motivo_cancelacion, creado_en, actualizado_en) VALUES
  (176, @neg, 33, @b_santi, @s_fade, '2026-12-15 00:00:00', '2026-12-15 00:40:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-15 00:04:00', '2026-12-15 00:40:00', NULL, NULL, NULL, '2026-12-13 16:15:00', '2026-12-15 00:40:00'),
  (177, @neg, @c_sofia, @b_leo, @s_barba, '2026-12-15 16:00:00', '2026-12-15 16:25:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-12-15 16:04:00', '2026-12-15 16:25:00', NULL, NULL, NULL, '2026-12-15 13:27:00', '2026-12-15 16:25:00'),
  (178, @neg, 34, @b_dani, @s_fade, '2026-12-15 21:00:00', '2026-12-15 21:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-15 21:01:00', '2026-12-15 21:42:00', NULL, NULL, NULL, '2026-12-15 19:17:00', '2026-12-15 21:42:00'),
  (179, @neg, @c_carlos, @b_santi, @s_barba, '2026-12-15 23:00:00', '2026-12-15 23:25:00', 'CANCELADA', 'PUBLICA', NULL, 'Barba', 20.00, 25, NULL, NULL, NULL, NULL, '2026-12-14 10:37:00', 'Cliente consiguió otro horario', '2026-12-14 03:37:00', '2026-12-14 10:37:00'),
  (180, @neg, @c_bruno, @b_leo, @s_corte, '2026-12-16 16:00:00', '2026-12-16 16:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-16 16:01:00', '2026-12-16 16:32:00', NULL, NULL, NULL, '2026-12-13 19:37:00', '2026-12-16 16:32:00'),
  (181, @neg, 35, @b_santi, @s_corte, '2026-12-16 17:00:00', '2026-12-16 17:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-16 17:03:00', '2026-12-16 17:33:00', NULL, NULL, NULL, '2026-12-16 08:35:00', '2026-12-16 17:33:00'),
  (182, @neg, 31, @b_dani, @s_barba, '2026-12-16 22:00:00', '2026-12-16 22:25:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-12-16 22:03:00', '2026-12-16 22:27:00', NULL, NULL, NULL, '2026-12-16 21:30:00', '2026-12-16 22:27:00'),
  (183, @neg, @c_mario, @b_dani, @s_fade, '2026-12-17 16:00:00', '2026-12-17 16:40:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-17 16:02:00', '2026-12-17 16:40:00', NULL, NULL, NULL, '2026-12-16 23:06:00', '2026-12-17 16:40:00'),
  (184, @neg, 38, @b_santi, @s_corte, '2026-12-17 22:30:00', '2026-12-17 23:00:00', 'NO_ASISTIO', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, '2026-12-17 22:35:00', NULL, NULL, '2026-12-17 22:45:00', NULL, NULL, '2026-12-17 10:49:00', '2026-12-17 22:45:00'),
  (185, @neg, @c_esteban, @b_leo, @s_corte, '2026-12-17 22:30:00', '2026-12-17 23:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-17 22:33:00', '2026-12-17 23:01:00', NULL, NULL, NULL, '2026-12-15 14:58:00', '2026-12-17 23:01:00'),
  (186, @neg, 36, @b_dani, @s_corte, '2026-12-18 16:00:00', '2026-12-18 16:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-18 16:03:00', '2026-12-18 16:30:00', NULL, NULL, NULL, '2026-12-18 11:12:00', '2026-12-18 16:30:00'),
  (187, @neg, @c_carlos, @b_santi, @s_fade, '2026-12-18 17:00:00', '2026-12-18 17:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-18 17:02:00', '2026-12-18 17:43:00', NULL, NULL, NULL, '2026-12-18 12:11:00', '2026-12-18 17:43:00'),
  (188, @neg, @c_juan, @b_leo, @s_fade, '2026-12-18 21:30:00', '2026-12-18 22:10:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-18 21:31:00', '2026-12-18 22:12:00', NULL, NULL, NULL, '2026-12-18 16:12:00', '2026-12-18 22:12:00'),
  (189, @neg, 36, @b_santi, @s_combo, '2026-12-19 16:00:00', '2026-12-19 16:50:00', 'CANCELADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, NULL, NULL, NULL, '2026-12-18 23:58:00', 'Tuvo un imprevisto y avisó', '2026-12-18 19:58:00', '2026-12-18 23:58:00'),
  (190, @neg, @c_bruno, @b_dani, @s_barba, '2026-12-19 16:30:00', '2026-12-19 16:55:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-12-19 16:31:00', '2026-12-19 16:56:00', NULL, NULL, NULL, '2026-12-19 14:22:00', '2026-12-19 16:56:00'),
  (191, @neg, 37, @b_dani, @s_barba, '2026-12-19 21:30:00', '2026-12-19 21:55:00', 'COMPLETADA', 'ADMIN', NULL, 'Barba', 20.00, 25, NULL, '2026-12-19 21:32:00', '2026-12-19 21:56:00', NULL, NULL, NULL, '2026-12-19 17:09:00', '2026-12-19 21:56:00'),
  (192, @neg, @c_esteban, @b_leo, @s_fade, '2026-12-19 22:00:00', '2026-12-19 22:40:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-19 22:02:00', '2026-12-19 22:41:00', NULL, NULL, NULL, '2026-12-19 17:58:00', '2026-12-19 22:41:00'),
  (193, @neg, @c_sofia, @b_leo, @s_cejas, '2026-12-20 15:00:00', '2026-12-20 15:15:00', 'COMPLETADA', 'PUBLICA', NULL, 'Cejas', 10.00, 15, NULL, '2026-12-20 15:04:00', '2026-12-20 15:15:00', NULL, NULL, NULL, '2026-12-19 12:38:00', '2026-12-20 15:15:00'),
  (194, @neg, @c_carlos, @b_leo, @s_fade, '2026-12-20 16:30:00', '2026-12-20 17:10:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte fade', 30.00, 40, NULL, '2026-12-20 16:32:00', '2026-12-20 17:11:00', NULL, NULL, NULL, '2026-12-18 05:41:00', '2026-12-20 17:11:00'),
  (195, @neg, 38, @b_santi, @s_corte, '2026-12-20 16:30:00', '2026-12-20 17:00:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-20 16:31:00', '2026-12-20 17:02:00', NULL, NULL, NULL, '2026-12-18 02:54:00', '2026-12-20 17:02:00'),
  (196, @neg, 32, @b_dani, @s_combo, '2026-12-20 19:00:00', '2026-12-20 19:50:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-20 19:02:00', '2026-12-20 19:52:00', NULL, NULL, NULL, '2026-12-20 17:48:00', '2026-12-20 19:52:00'),
  (197, @neg, 34, @b_dani, @s_cejas, '2026-12-21 20:30:00', '2026-12-21 20:45:00', 'COMPLETADA', 'ADMIN', NULL, 'Cejas', 10.00, 15, NULL, '2026-12-21 20:31:00', '2026-12-21 20:47:00', NULL, NULL, NULL, '2026-12-21 19:16:00', '2026-12-21 20:47:00'),
  (198, @neg, @c_diego, @b_leo, @s_corte, '2026-12-21 21:00:00', '2026-12-21 21:30:00', 'COMPLETADA', 'PUBLICA', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-21 21:01:00', '2026-12-21 21:31:00', NULL, NULL, NULL, '2026-12-20 12:06:00', '2026-12-21 21:31:00'),
  (199, @neg, 35, @b_santi, @s_corte, '2026-12-22 16:00:00', '2026-12-22 16:30:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-22 16:02:00', '2026-12-22 16:30:00', NULL, NULL, NULL, '2026-12-22 11:27:00', '2026-12-22 16:30:00'),
  (200, @neg, @c_mario, @b_dani, @s_corte, '2026-12-22 16:30:00', '2026-12-22 17:00:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte clásico', 25.00, 30, NULL, '2026-12-22 16:31:00', '2026-12-22 17:03:00', NULL, NULL, NULL, '2026-12-22 10:51:00', '2026-12-22 17:03:00');
INSERT IGNORE INTO cita (id, negocio_id, cliente_id, barbero_id, servicio_id, inicio, fin, estado, origen, retencion_hasta, servicio_nombre, precio, duracion_min, aviso_no_llega_en, inicio_atencion_en, completado_en, no_show_en, cancelada_en, motivo_cancelacion, creado_en, actualizado_en) VALUES
  (201, @neg, 33, @b_leo, @s_combo, '2026-12-22 22:30:00', '2026-12-22 23:20:00', 'COMPLETADA', 'ADMIN', NULL, 'Corte + barba', 40.00, 50, NULL, '2026-12-22 22:33:00', '2026-12-22 23:21:00', NULL, NULL, NULL, '2026-12-22 20:21:00', '2026-12-22 23:21:00');

-- SELLO_CITA (+1) para toda cita COMPLETADA historica que aun no tenga evento.
INSERT IGNORE INTO evento_sello (negocio_id, cliente_id, cita_id, tipo, delta, servicio_id, barbero_id, creado_en)
SELECT c.negocio_id, c.cliente_id, c.id, 'SELLO_CITA', 1, c.servicio_id, c.barbero_id, c.completado_en
FROM cita c
WHERE c.negocio_id = @neg
  AND c.estado = 'COMPLETADA'
  AND c.completado_en IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM evento_sello e WHERE e.cita_id = c.id);

-- Visitas sin cita (VISITA_LOCAL +1) para fidelidad; claves demo idempotentes.
INSERT IGNORE INTO evento_sello (negocio_id, cliente_id, cita_id, tipo, delta, motivo, usuario_id, clave_idempotencia, creado_en) VALUES
  (@neg, 31, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-01', '2026-11-09 18:00:00'),
  (@neg, @c_mario, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-02', '2026-11-14 22:30:00'),
  (@neg, @c_sofia, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-03', '2026-11-21 16:30:00'),
  (@neg, @c_diego, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-04', '2026-11-28 21:00:00'),
  (@neg, 32, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-05', '2026-12-03 18:00:00'),
  (@neg, @c_juan, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-06', '2026-12-07 17:30:00'),
  (@neg, @c_bruno, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-07', '2026-12-08 17:30:00'),
  (@neg, @c_esteban, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-08', '2026-12-14 18:00:00'),
  (@neg, 38, NULL, 'VISITA_LOCAL', 1, 'Visita sin cita', @admin, 'demo-est-visita-09', '2026-12-21 16:30:00');

-- Canjes de premio (-10 sellos); claves demo idempotentes.
INSERT IGNORE INTO evento_sello (negocio_id, cliente_id, cita_id, tipo, delta, motivo, usuario_id, clave_idempotencia, creado_en) VALUES
  (@neg, @c_sofia, NULL, 'CANJE', -10, 'Canje de premio: Corte gratis', @admin, 'demo-est-canje-01', '2026-12-18 17:00:00'),
  (@neg, @c_mario, NULL, 'CANJE', -10, 'Canje de premio: Corte gratis', @admin, 'demo-est-canje-02', '2026-12-21 17:30:00');

-- Recalcular no-show de los clientes del negocio para que la ficha quede coherente.
UPDATE cliente c SET
  c.no_show_total = (
    SELECT COUNT(*) FROM cita ci
    WHERE ci.cliente_id = c.id AND ci.negocio_id = c.negocio_id AND ci.estado = 'NO_ASISTIO'
  ),
  c.ultimo_no_show_en = (
    SELECT MAX(ci.no_show_en) FROM cita ci
    WHERE ci.cliente_id = c.id AND ci.negocio_id = c.negocio_id AND ci.estado = 'NO_ASISTIO'
  )
WHERE c.negocio_id = @neg;

-- Resumen de control.
SELECT estado, COUNT(*) AS citas FROM cita WHERE negocio_id = @neg GROUP BY estado ORDER BY estado;
SELECT DATE_FORMAT(CONVERT_TZ(inicio, '+00:00', '-05:00'), '%Y-%m') AS mes, COUNT(*) AS citas, SUM(estado = 'COMPLETADA') AS completadas, COALESCE(SUM(CASE WHEN estado = 'COMPLETADA' THEN precio END), 0) AS ingresos FROM cita WHERE negocio_id = @neg GROUP BY mes ORDER BY mes;
SELECT COUNT(*) AS eventos_fidelidad FROM evento_sello WHERE negocio_id = @neg;
