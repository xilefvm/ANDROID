<h1 align="center">Kylqex</h1>

<p align="center">
  <strong>Un asistente de IA que vive en tu teléfono.</strong><br>
  <em>Chat, voz, visión y documentos. Todo local, nada sale del dispositivo.</em>
</p>

<p align="center">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white">
  <img alt="LiteRT-LM" src="https://img.shields.io/badge/LiteRT--LM-0.20-4285F4">
  <img alt="Idiomas" src="https://img.shields.io/badge/idiomas-ES%20%C2%B7%20CA%20%C2%B7%20EN-12152E">
</p>

Kylqex es un asistente de IA para Android que ejecuta los modelos en el dispositivo. El proyecto está escrito en Kotlin y Jetpack Compose, y está disponible en castellano, catalán e inglés.

## Funciones

- Chat local con respuestas en streaming, historial y asistentes configurables.
- Catálogo de modelos LiteRT-LM filtrado por arquitectura, RAM y espacio libre. Kylqex verifica la huella SHA-256 de los modelos de texto antes de usarlos.
- Búsqueda e importación de modelos `.litertlm` del almacenamiento compartido. En Android 11 o posterior, la búsqueda en el dispositivo requiere autorizar el acceso a todos los archivos.
- Perfiles personal y profesional, con skills que se muestran según el perfil y las capacidades del modelo activo.
- Taller de prompts con borradores, plantillas, vista previa, biblioteca y mejora con el modelo local. Las skills se pueden crear manualmente o con el asistente guiado.
- Fotos, audio, documentos y acciones del teléfono, según el modelo y el dispositivo. Las llamadas, mensajes, eventos y alarmas se preparan en tarjetas que el usuario confirma.

La conexión a Internet se usa para consultar el catálogo, descargar modelos y buscar actualizaciones. El chat y el taller pueden funcionar sin conexión una vez instalado el modelo. El dictado requiere un reconocedor local de Android y la lectura en voz alta requiere una voz sin conexión instalada.

GitHub Actions actualiza el catálogo a diario y permite lanzarlo manualmente desde **Actions → Actualizar catálogo de modelos**. Publica el JSON en `Kylqex/catalog/models.json` cuando cambia. Si el catálogo publicado no está disponible, la app consulta Hugging Face y ModelScope directamente.

## Arquitectura

```mermaid
flowchart LR
    UI["Compose UI<br/>ChatScreen · Screens"] --> VM["AppViewModel"]
    VM --> LLM["Llm.kt<br/>LiteRT-LM en GPU o CPU"]
    VM --> STORE["Store.kt<br/>chats cifrados en reposo"]
    VM --> ACT["Actions.kt<br/>tarjetas que confirma el usuario"]
    VM --> CAT["Sources.kt<br/>catálogo de modelos"]
    CAT --> HF[("Hugging Face")]
    CAT --> MS[("ModelScope")]
    MAINT["Maintenance.kt<br/>WorkManager"] --> GH[("GitHub Releases")]
    MAINT --> CAT
```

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
