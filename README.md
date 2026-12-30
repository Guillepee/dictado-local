# Dictado Local

Proyecto personal de dictado offline, Android primero. No necesita servidor, cuenta ni suscripción. Nombre de trabajo provisional.

## Estado: primer incremento (0.1.0, no validado en dispositivo)

- Captura PCM mono 16 kHz desde micrófono, máximo 60 segundos.
- Selección explícita de idioma e importación/reemplazo de archivos TinyASR TZF y Silero VAD ONNX, incluidos GZIP.
- Interfaz SpeechEngine + registro; primer adaptador TinyASR mediante JNI y API C real.
- Transcripción local de una grabación completa, texto editable y copia manual.
- Sin permiso INTERNET ni almacenamiento de audio en disco. No hay backend.

Aún no es sustituto diario de Wispr Flow: faltan integración global Android, streaming, caché de modelos, catálogo de motores, diccionario y pruebas de calidad. No se ha compilado ni ejecutado en Android todavía.

## Preparar modelos

Descargar el paquete compatible con español y Silero VAD desde el repositorio oficial:
https://huggingface.co/TelegramMessenger/TinyASR/tree/main/models
En la app importar el archivo TZF (o TZF.GZ) y silero_vad.onnx (o .gz). Seleccionar es.
La importación actual permite reemplazar los archivos, no verifica su formato antes del primer uso.

## Compilar (Linux / Android Studio)

Instalar Java 17, Gradle 8.9, SDK Android 35, NDK 27.2.12479018, CMake 3.22.1, Rust y cargo-ndk.
Configurar ANDROID_HOME y ANDROID_NDK_HOME. Ejecutar:

    rustup target add aarch64-linux-android
    cargo install cargo-ndk --version 3.5.4 --locked
    scripts/build-native.sh
    gradle :app:assembleDebug

El workflow Android debug build intenta automatizarlo. La salida esperada es app/build/outputs/apk/debug/app-debug.apk (arm64-v8a).
Instalar únicamente en un dispositivo de prueba y comprobar compatibilidad antes de usar normalmente.

## Arquitectura y próximos pasos

Ver docs/architecture.md. El proyecto usa GPL-3.0 por su dependencia TinyASR (https://github.com/dkaraush/tinyasr) y no incluye pesos ni binarios de terceros. Conservar atribución/licencias al distribuir.
