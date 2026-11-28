-- 01_datos_prueba_auth.sql  ·  Datos de prueba de auth_db
-- Usuarios de demostracion (hash BCrypt, costo 10):
--   admin    / admin1234     (ADMINISTRADOR)
--   vendedor / vendedor1234  (VENDEDOR)
-- Es seguro ejecutarlo varias veces: no duplica usuarios.
\connect auth_db

INSERT INTO usuarios (nombre_usuario, contrasena_hash, rol) VALUES
  ('admin',    '$2a$10$k6HQXQVAu/qpCcdwpI9JXOewqLKz4RYlMqXgsLC2oU5YCPlZeTkfe', 'ADMINISTRADOR'),
  ('vendedor', '$2a$10$OKD9U4VFUTgxdtO3TnAec..T4XLKCLFmxzqzPj3wvX8zL3w.Q8uMq', 'VENDEDOR')
ON CONFLICT (nombre_usuario) DO NOTHING;
