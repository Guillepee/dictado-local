# Dictado Local

Proyecto personal de dictado offline, Android primero. No necesita servidor, cuenta ni suscripción. Nombre de trabajo provisional.

## Estado: 0.7.0 (actualizaciones desde GitHub)

- Captura PCM mono 16 kHz desde micrófono, máximo 60 segundos.
- Selección explícita de idioma e importación/reemplazo de archivos TinyASR TZF y Silero VAD ONNX, incluidos GZIP.
- Interfaz SpeechEngine + registro; primer adaptador TinyASR mediante JNI y API C real.
- Transcripción local de una grabación completa, texto editable y copia manual.
- Sin almacenamiento de audio en disco. No hay backend. El permiso INTERNET se utiliza para descargar modelos desde Hugging Face y buscar/descargar actualizaciones públicas desde GitHub.

Aún no es sustituto diario de Wispr Flow: faltan streaming, caché de modelos, catálogo de motores y pruebas de calidad. La versión 0.1.0 compiló y fue probada por el usuario en un Moto G56: reconocimiento rápido y funcional. El usuario también confirmó el funcionamiento de la descarga en la versión 0.2.0. La versión 0.3.0 fue probada con éxito por el usuario dictando en ChatGPT. El usuario confirmó que el botón arrastrable de 0.4.0 funciona en WhatsApp; 0.4.1 centra geométricamente el cuadrado de detener. La versión 0.5.0 incorpora una opción de puntuación natural para español: al unir fragmentos de TinyASR, omite un punto final intermedio si la pausa estimada es de hasta 0,75 segundos, preservando signos de interrogación, exclamación, puntos suspensivos, abreviaturas y el punto final del dictado. Si se desactiva la opción se conserva el resultado original. No añade otro modelo ni servidor. Es una heurística; hay que ajustar el umbral con dictados reales.

## Diccionario personalizado

Activá **Usar diccionario personalizado** y tocá **Editar diccionario** para crear una regla: texto reconocido (por ejemplo, `git lab`) → reemplazo (`GitLab`). Las reglas pueden editarse, desactivarse o eliminarse. No vienen precargadas. Se aplican tanto al dictado dentro de la app como al flotante, después de la puntuación y antes de mostrar o insertar el texto. No distinguen mayúsculas, respetan límites de palabras, priorizan frases más largas y no encadenan reemplazos. La grafía de salida es exactamente la configurada; no se corrigen variantes no previstas. Los cambios se aplican al próximo dictado. Se guardan únicamente las reglas en preferencias privadas; no hay historial, audio persistido ni servidor.

## Actualizar desde la aplicación

A partir de 0.7.0: abrir **Buscar actualizaciones**, tocar **Buscar actualizaciones** en el diálogo y, si hay una versión superior, descargarla. La aplicación comprueba SHA-256, identificador de paquete, versión y la identidad del certificado de firma antes de abrir el instalador de Android. Android puede solicitar permiso para instalar aplicaciones desde Dictado Local una vez; el usuario debe confirmar cada instalación. No hay instalación silenciosa, ni consulta periódica, ni credenciales. La inferencia continúa sin Internet. Se utiliza exclusivamente el repositorio público Guillepee/dictado-local.

La automatización publica el APK estable firmado como GitHub Release de main después de superar las pruebas. Se requiere aumentar versionName (formato numérico X.Y.Z) y versionCode para cada release nuevo. No se sobrescriben releases existentes. La primera versión con actualizador se instala manualmente sobre 0.6.0.

## Dictado flotante (Android 13 o superior)

1. Descargar los modelos dentro de Dictado Local; seleccionar el idioma.
2. Pulsar **Activar dictado flotante**, conceder permiso de micrófono y habilitar Dictado Local en los ajustes de accesibilidad de Android.
3. Abrir una aplicación y tocar un campo de texto: cuando el teclado esté visible aparecerá un botón circular con micrófono, inicialmente encima del teclado. Pulsarlo para hablar y pulsar el cuadrado rojo para transcribir e insertar en el cursor; no se envía el mensaje automáticamente.
4. Arrastrar el botón con el dedo para moverlo por la pantalla; el desplazamiento no inicia ni termina una grabación. La posición se guarda localmente y se limita al espacio visible. El círculo mide 44 dp y su zona táctil 48 dp; el botón de cancelar solo aparece durante una sesión activa.
5. Cerrar el teclado o cambiar de campo cancela una sesión pendiente. No se muestra en contraseñas ni en campos que solicitan no personalizar el teclado. El servicio usa metadatos de foco e inserta texto mediante la API de accesibilidad; no lee el texto existente ni registra las pulsaciones. No reemplaza el teclado y no requiere conexión para dictar.

Pruebas manuales pendientes para 0.4.0: arrastrar sin grabar, persistencia tras cerrar teclado, rotación, grabar y cancelar desde la nueva posición, WhatsApp, Gmail, campo de contraseña, cambio de campo durante la grabación, cierre del teclado, posición del cursor en mitad de texto y cancelación. Los editores personalizados pueden no ser compatibles.

## Preparar modelos

En la aplicación pulsar **Descargar modelos necesarios** o descargar TinyASR y Silero VAD individualmente. La descarga es desde el repositorio oficial de TelegramMessenger/TinyASR; comprueba SHA-256 del archivo comprimido y reemplaza el modelo solo después de validar y descomprimir por completo. También se mantiene la importación manual. Seleccionar `es` para español. Una vez instalados los modelos, el dictado no necesita conexión.

## Firma estable de distribución

Los APK de depuración siguen siendo para pruebas y no son actualizables entre runners. La firma de distribución usa una clave PKCS12 permanente, propiedad del usuario. En este repositorio ya se registró mediante GitHub Actions Secrets y la huella pública del certificado. No regenerar una clave si ya está configurada. Para una instalación nueva e independiente del repositorio, desde un PC de confianza con Java 17, OpenSSL y GitHub CLI autenticado se puede ejecutar:

    bash scripts/setup-signing.sh

El script genera la clave fuera de Git (o reutiliza la existente), solicita su contraseña sin mostrarla, sube la clave cifrada y la contraseña a GitHub Actions Secrets, fija la huella pública del certificado en una variable y dispara una compilación. Guardá una copia segura del archivo PKCS12 y su contraseña por separado. No publiques estos archivos ni compartas la contraseña.

La compilación de main produce el artefacto **dictado-local-signed** solo cuando existen los dos secretos y la huella coincide con el APK firmado. Los secretos no se usan en pull requests. Si no se ha configurado la clave, solo se genera el artefacto debug. El primer APK permanentemente firmado requiere desinstalar la antigua versión debug una última vez. Las futuras actualizaciones con el mismo certificado y un versionCode creciente conservarán modelos y configuración.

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
