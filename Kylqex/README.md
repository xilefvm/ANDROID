# Kylqex

Kylqex es un asistente de IA para Android que ejecuta los modelos en el dispositivo. El proyecto está escrito en Kotlin y Jetpack Compose, y está disponible en castellano, catalán e inglés.

## Funciones

- Chat local con respuestas en streaming, historial y asistentes configurables.
- Catálogo de modelos LiteRT-LM filtrado por arquitectura, RAM y espacio libre. Kylqex verifica la huella SHA-256 de los modelos de texto antes de usarlos.
- Perfiles personal y profesional, con skills que se muestran según el perfil y las capacidades del modelo activo.
- Taller de prompts con borradores, plantillas, vista previa, biblioteca y mejora con el modelo local. Las skills se pueden crear manualmente o con el asistente guiado.
- Fotos, audio, documentos y acciones del teléfono, según el modelo y el dispositivo. Las llamadas, mensajes, eventos y alarmas se preparan en tarjetas que el usuario confirma.

La conexión a Internet se usa para consultar el catálogo, descargar modelos y buscar actualizaciones. El chat y el taller pueden funcionar sin conexión una vez instalado el modelo. El dictado requiere un reconocedor local de Android y la lectura en voz alta requiere una voz sin conexión instalada.

## Requisitos

- Android 10 o posterior para instalar la app. La inferencia de texto usa los binarios LiteRT-LM para ARM64 y x86_64.
- Android 12 o posterior y reconocimiento local disponible para el dictado. La lectura de PDF requiere Android 15 o posterior. La generación de imágenes requiere un dispositivo ARM64 con GPU compatible.
- Para compilar, JDK 25 y Android SDK Platform 37.2. Configura la ruta del SDK en Android Studio, con `ANDROID_HOME` o en `local.properties`.

## Compilar y probar

Desde la carpeta `Kylqex/`:

En Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

En macOS o Linux:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`. Las versiones de distribución usan el paquete `app.kylqex` y el certificado **Felix VM**. Consulta la [guía de publicación](docs/publicar-actualizaciones.md) para compilar y verificar un APK firmado.

## Repositorio y licencias

Este proyecto forma parte del repositorio [xilefvm/ANDROID](https://github.com/xilefvm/ANDROID). El código se distribuye bajo la [licencia MIT](../LICENSE) y la tipografía Bricolage Grotesque bajo la [SIL Open Font License 1.1](app/src/main/assets/licenses/BricolageGrotesque-OFL.txt). Cada modelo descargable conserva la licencia de su editor.
