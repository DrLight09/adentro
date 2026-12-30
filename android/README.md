# Adentro para Android (nativo)

La única app Android. El APK anterior se retiró (historial de Git); la web sigue en `src/`.

## Primera vez: clave de firma
1. Ejecuta `bash android/tools/crear-clave.sh` (Linux, Git Bash o Termux).
2. Sigue lo que imprime: dos secretos en GitHub y dos copias de seguridad.

## Compilar
Cada subida que cambie `android/` compila en GitHub Actions («Android nativo»).
El APK está en la ejecución, en Artifacts → `adentro-beta`.
Sin los secretos, compila y prueba, pero falla antes de publicar el APK.

## Módulos
`app` (navegación y ajustes) · `core:ui` (tema) · `core:media` (MediaStore y miniaturas) · `feature:gallery` · `core:duplicates` (motor) · `feature:duplicates`.

## Documentos
`docs/DECISIONES.md`, `docs/INVENTARIO.md`, `docs/BANCO-DUPLICADOS.md`, `docs/EDITOR-PRUEBA.md`, `docs/DUPLICADOS.md`, `docs/ARQUITECTURA.md`, `docs/HISTORIAL.md`.
