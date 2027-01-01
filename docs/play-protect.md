# Pendiente: revisión de Google Play Protect

**Fecha:** 2027-01-01  
**Estado:** pendiente; diagnóstico sin confirmar.  
**Proyecto:** Voice (Android), paquete `com.localdictation.app`.

## Observación

Al intentar actualizar Voice desde la aplicación, Play Protect mostró dos avisos:
1. Recomendación de analizar la aplicación porque todavía no estaba verificada.
2. Bloqueo por considerar que la aplicación podría ser dañina.

El usuario indicó que desea retomar esta tarea más adelante. No se ha enviado ninguna apelación ni se ha modificado la aplicación para eludir Play Protect. No se deben publicar las capturas del dispositivo en el repositorio.

## Contexto técnico

Voice es un proyecto de dictado local. La inferencia se ejecuta en el dispositivo, sin servidor de audio ni historial. La distribución actual es mediante GitHub Releases y APK con firma estable. El actualizador verifica la identidad del paquete, versión, firma y la integridad del archivo antes de abrir el instalador del sistema; la instalación requiere autorización del usuario.

El manifiesto incluye:
- `RECORD_AUDIO` para el dictado iniciado por el usuario.
- `INTERNET` para descargar modelos y actualizaciones.
- `REQUEST_INSTALL_PACKAGES` para las actualizaciones de GitHub.
- Un servicio de accesibilidad protegido por `BIND_ACCESSIBILITY_SERVICE` para detectar campos de escritura, mostrar el botón flotante e insertar el texto dictado.

La distribución externa y el uso de permisos sensibles podrían estar relacionados con la alerta, pero no constituyen por sí mismos una prueba de falso positivo. La causa concreta aún se desconoce.

## Plan para retomar

- [ ] Obtener el texto expandido de «Más detalles» del segundo aviso y confirmar la versión exacta del APK bloqueado.
- [ ] Revisar el manifiesto, permisos, código del servicio de accesibilidad, tratamiento de datos, actualizador, dependencias nativas y proceso de compilación/firma.
- [ ] Verificar la procedencia, firma y hash del APK publicado; documentar versión, URL de release y huella pública del certificado. Nunca compartir la clave privada ni sus contraseñas.
- [ ] Si el análisis es consistente con una clasificación errónea, presentar una apelación en inglés a Google Play Protect con los detalles técnicos, enlace al repositorio y APK, propósito de los permisos y capturas pertinentes sin información personal.
- [ ] Registrar la respuesta de Google y volver a probar la instalación con Play Protect habilitado.
- [ ] Evaluar, solo si resulta necesario, una distribución adicional mediante Google Play. Requeriría revisar las políticas de accesibilidad y eliminar el autoactualizador externo de la variante que se distribuya por Play Store.

## Borrador de mensaje para Google (no enviado)

> Hello Google Play Protect team,
>
> I am developing Voice (package com.localdictation.app), an open-source Android voice dictation application that performs speech recognition locally on the device. A signed APK distributed through our GitHub Releases has been flagged and blocked by Play Protect.
>
> Voice uses the microphone only for user-initiated dictation. Its accessibility service provides a floating dictation button and inserts the dictated text into the user's focused editor. Audio is processed on-device and no dictation history is stored. Internet access is used for model downloads and application updates. The updater verifies package identity, signing certificate and version before opening the Android package installer.
>
> Could you review this classification and clarify the specific reason for the warning? If the APK has been incorrectly classified, we request a correction. We are willing to address any genuine security or policy issue identified during the review.
>
> Source repository: https://github.com/Guillepee/dictado-local
>
> Affected release, APK URL, SHA-256, certificate fingerprint and warning details: to be confirmed before submitting.
>
> Thank you.

Formulario oficial: https://support.google.com/googleplay/android-developer/contact/protectappeals?hl=en

Guía de Google: https://developers.google.com/android/play-protect/warning-dev-guidance

Políticas relevantes:
- https://support.google.com/googleplay/android-developer/answer/10964491
- https://support.google.com/googleplay/android-developer/answer/12085295

## Criterio de cierre

La causa concreta está identificada y remediada, y la instalación/actualización de Voice funciona con las protecciones del sistema activas; o queda documentada la decisión de Google y la alternativa de distribución elegida. No se desactiva Play Protect, no se cambia de firma para evitar controles y no se promete que una apelación vaya a ser aceptada.
