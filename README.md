# Voice

Proyecto personal de dictado offline, Android primero. No necesita servidor, cuenta ni suscripción. Anteriormente Dictado Local.

## Estado: 0.14.0 (sistema de diseño compartido)

- VoiceDesign centraliza paleta, jerarquía tipográfica, espaciado, bordes, campos, botones, tarjetas, interruptores, listas y diálogos. Ver [sistema de diseño](docs/design-system.md).
- Se migran inicio, ajustes, guía de comandos, diccionario, catálogo de modelos, actualizador, confirmaciones y flotante. Los mensajes de Android/Play Protect siguen perteneciendo al sistema operativo.
- Iconografía Lucide original; rojo para grabación activa y eliminación. Se conserva el logo propio y la lógica de dictado.

- Ajustes → Dictado → Puntuación: Original (sin ajustes), Natural (pausas hasta 0,75 s, valor anterior) o Fluida (hasta 1,5 s). Conserva las preferencias existentes. Incluye más palabras comunes del español rioplatense; no modifica el modelo acústico.
- Los comandos reconocen también «interrogante» y evitan duplicar signos de apertura producidos por el modelo. Se indica en pantalla cuando los comandos están activos durante el dictado.

- Dictados de hasta 5 minutos con streaming; el modo clásico mantiene 60 segundos. El límite de cola de audio no aumenta con la duración.
- Comandos de voz opcionales en español, en Ajustes → Dictado. Consulta la lista desde la app. Funcionan también en el flotante y no ejecutan acciones del sistema.

- Botones independientes para activar/configurar el dictado flotante y abrir Ajustes, con borde azul, iconos y respuesta visual al toque. El flotante activo se distingue por su texto y fondo azul suave. Los iconos panel-top y settings utilizan los trazados originales de [Lucide 0.456.0](https://github.com/lucide-icons/lucide/tree/0.456.0/icons), adaptados a Android VectorDrawable (licencia ISC incluida en `app/src/main/res/raw/lucide_license.txt`).

- Ajustes en una pantalla independiente, secciones plegables (solo una abierta a la vez), navegación de regreso al dictado y acceso directo a actualizaciones.

- Nueva identidad azul Francia (#1746D1), icono de ondas en V, botón flotante y pantalla principal rediseñada. Los ajustes y modelos siguen disponibles. No cambia el identificador del paquete, firma ni archivos del actualizador.

- Captura PCM mono 16 kHz desde micrófono, máximo 5 minutos con streaming (60 segundos en modo clásico).
- Selección explícita de idioma e importación/reemplazo de archivos TinyASR TZF y Silero VAD ONNX, incluidos GZIP.
- Interfaz SpeechEngine + registro; primer adaptador TinyASR mediante JNI y API C real.
- Transcripción local de una grabación completa, texto editable y copia manual.
- Sin almacenamiento de audio en disco. No hay backend. El permiso INTERNET se utiliza para descargar modelos desde Hugging Face y buscar/descargar actualizaciones públicas desde GitHub.

El catálogo incorpora paquetes de TinyASR; integrar otros formatos y probar la calidad en distintos idiomas sigue pendiente. La versión 0.1.0 compiló y fue probada por el usuario en un Moto G56: reconocimiento rápido y funcional. El usuario también confirmó el funcionamiento de la descarga en la versión 0.2.0. La versión 0.3.0 fue probada con éxito por el usuario dictando en ChatGPT. El usuario confirmó que el botón arrastrable de 0.4.0 funciona en WhatsApp; 0.4.1 centra geométricamente el cuadrado de detener. La versión 0.5.0 incorpora una opción de puntuación natural para español: al unir fragmentos de TinyASR, omite un punto final intermedio si la pausa estimada es de hasta 0,75 segundos, preservando signos de interrogación, exclamación, puntos suspensivos, abreviaturas y el punto final del dictado. Si se desactiva la opción se conserva el resultado original. No añade otro modelo ni servidor. Es una heurística; hay que ajustar el umbral con dictados reales.

## Catálogo de modelos

En Ajustes → Modelos de reconocimiento → Catálogo de modelos se pueden buscar 38 paquetes oficiales TinyASR por idioma o código, descargar/activar, cambiar entre paquetes instalados y eliminar los que no están activos. El paquete de español/inglés/italiano/portugués utiliza el mismo archivo privado asr.tzf de versiones anteriores: no se mueve ni se descarga de nuevo. El resto tiene archivos independientes. Silero VAD se conserva como archivo compartido. La activación comprueba que el runtime cargue el paquete antes de cambiar el modelo seleccionado. El idioma elegido se guarda por paquete y se aplica también al dictado flotante. El catálogo está incluido en la aplicación, no requiere conexión para consultarlo.

Los hashes SHA-256 de los archivos comprimidos corresponden a los publicados en [el manifiesto oficial](https://huggingface.co/TelegramMessenger/TinyASR/blob/main/checkpoints/manifest.json); los tamaños aproximados provienen del [directorio de modelos](https://huggingface.co/TelegramMessenger/TinyASR/tree/main/models). Los archivos se descargan únicamente cuando se solicita. No hay inferencia remota. La importación manual .tzf/.tzf.gz tiene un espacio personalizado independiente y conserva los paquetes oficiales; no ejecuta código descargado. Si el modelo anterior era una importación manual de otros idiomas, conviene importarlo nuevamente en ese espacio; el archivo anterior queda intacto. Nuevas arquitecturas como Whisper requieren un adaptador de motor en una nueva versión de Voice.

## Diccionario personalizado

Activá **Usar diccionario personalizado** y tocá **Editar diccionario** para crear una regla: texto reconocido (por ejemplo, `git lab`) → reemplazo (`GitLab`). Las reglas pueden editarse, desactivarse o eliminarse. No vienen precargadas. Se aplican tanto al dictado dentro de la app como al flotante, después de la puntuación y antes de mostrar o insertar el texto. No distinguen mayúsculas, respetan límites de palabras, priorizan frases más largas y no encadenan reemplazos. La grafía de salida es exactamente la configurada; no se corrigen variantes no previstas. Los cambios se aplican al próximo dictado. Se guardan únicamente las reglas en preferencias privadas; no hay historial, audio persistido ni servidor.

## Caché del modelo

Por defecto se conserva el modelo TinyASR y Silero VAD cargados durante 2 minutos **desde el final de cada sesión**. En **Caché del modelo** se puede elegir desactivada, 30 segundos, 2, 5 o 10 minutos. **Liberar modelo de RAM** solicita la liberación inmediata si está inactivo, o al terminar/cancelar la sesión si está en uso. La caché se comparte entre la app y el servicio de dictado flotante (mismo proceso); conserva una sola pareja de modelos y usa una cesión exclusiva durante cada reconocimiento, tanto streaming como tradicional. Al cambiar archivos se invalida el modelo cargado; la memoria se libera también ante avisos de presión de Android, y si el proceso termina. No se carga por adelantado ni se realizan inferencias o consultas de red durante la inactividad. Un modelo en RAM aún consume memoria y la mejora de tiempo real depende del teléfono. No incluye audio, textos, historial ni información personal. La pantalla de resultados dentro de la app indica si reutilizó el modelo o lo cargó de nuevo.

## Comandos de voz

Activar **Comandos de voz (español)** en Ajustes → Dictado. Está desactivado por defecto. Decir «nueva línea» o «nuevo párrafo» inserta saltos de línea. Para signos, decir «comando coma», «comando punto», «comando punto y coma», «comando dos puntos», «comando puntos suspensivos», «comando abrir interrogación», «comando cerrar interrogación», «comando abrir exclamación» o «comando cerrar exclamación». Se procesan localmente sobre la transcripción, antes del diccionario, tanto en la vista provisional como en el resultado definitivo. No ejecutan acciones del sistema ni envían mensajes. Las palabras de puntuación sin prefijo se mantienen literales. Si se quiere dictar literalmente las frases de formato, se debe desactivar la opción. También admite «abrir interrogante» y «cerrar interrogante». La exactitud depende del texto reconocido por TinyASR.

## Dictado en streaming

La opción **Inferencia en streaming** (activada por defecto) usa la API de sesiones en vivo de TinyASR, con bloques de 320 ms de PCM a 16 kHz. El hilo de captura no espera al de inferencia: una cola acotada almacena aproximadamente 60 s de audio pendiente como máximo, independientemente de los 5 minutos permitidos, sin persistir audio. La sesión se abre y se libera en un único hilo. TinyASR proporciona texto parcial provisional y palabras confirmadas con el beam final de 4. Al detener el dictado, se consume el resto de la cola y se finaliza la sesión; no se vuelve a ejecutar el reconocimiento sobre todo el audio.

**Mostrar texto provisional mientras hablo** permite ver una vista previa corregible, tanto dentro de la app como en un globo flotante compacto no interactivo. Solo el resultado final se inserta en el editor externo (nunca se reescribe texto que ya estaba en él). Mantener desactivada la vista previa conserva la ventaja del procesamiento concurrente. Desactivar el streaming recupera el modo anterior por grabación completa. La puntuación natural y el diccionario se aplican también en streaming. Al cancelar o cambiar de campo no se inserta texto y se libera la sesión. No hay historial ni envío de audio. La pantalla principal muestra el tiempo aproximado desde terminar la captura hasta obtener el texto, para comparar ambos modos; la medida excluye la inserción en la aplicación destino. La mejora real de latencia y calidad requiere pruebas de dispositivo.

## Actualizar desde la aplicación

Abrir **Buscar actualizaciones** en Ajustes: la consulta se inicia automáticamente. Si hay una versión superior, tocar **Actualizar ahora** una sola vez; Voice descarga, verifica y abre automáticamente el instalador de Android. La aplicación comprueba SHA-256, identificador de paquete, versión y la identidad del certificado de firma antes de abrir el instalador de Android. Android puede solicitar permiso para instalar aplicaciones desde Voice una vez; el usuario debe confirmar cada instalación. No hay instalación silenciosa, ni consulta periódica, ni credenciales. La inferencia continúa sin Internet. Se utiliza exclusivamente el repositorio público Guillepee/dictado-local.

La automatización publica el APK estable firmado como GitHub Release de main después de superar las pruebas. Se requiere aumentar versionName (formato numérico X.Y.Z) y versionCode para cada release nuevo. No se sobrescriben releases existentes. La primera versión con actualizador se instala manualmente sobre 0.6.0.

## Dictado flotante (Android 13 o superior)

1. Descargar los modelos dentro de Voice; seleccionar el idioma.
2. Pulsar **Activar dictado flotante**, conceder permiso de micrófono y habilitar Voice en los ajustes de accesibilidad de Android.
3. Abrir una aplicación y tocar un campo de texto: cuando el teclado esté visible aparecerá un botón circular azul con el símbolo Voice, inicialmente encima del teclado. Pulsarlo para hablar y pulsar el cuadrado rojo para transcribir e insertar en el cursor; no se envía el mensaje automáticamente.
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
