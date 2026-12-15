# Kylqex — notas históricas de diseño

Consulta el [README](../README.md) para ver el estado y los requisitos de la versión actual.

**Para qué:** un chat de IA en Android con las funciones de un asistente tipo "AI Chat" (chat, asistentes con personalidad, historial),
pero 100 % en el teléfono: sin cuenta, sin servidores, sin analítica. Uso personal.

**Objetivos**
- Detectar la RAM del teléfono y recomendar el modelo que irá fluido.
- Descargar modelos gratuitos y sin registro desde Hugging Face (`litert-community`), una vez; luego todo offline.
- Chat con respuesta en streaming, historial local, asistentes predefinidos y propios.
- Estética propia: oscura, fondo "aurora" animado, burbujas de cristal.

**No-objetivos (por ahora):** generación de imágenes, voz, visión, publicación en Play Store, sincronización.

**Anti-objetivos:** cualquier tráfico de red que no sea la descarga de un modelo; nada de la marca, textos o recursos de la app original.

**Enfoques considerados**
| enfoque | pros | contras |
| --- | --- | --- |
| llama.cpp (GGUF) vía JNI | catálogo enorme | sin binding oficial, compilar C++/NDK |
| **LiteRT-LM (elegido)** | oficial Google, AAR en Maven, GPU, sin NDK | solo modelos `.litertlm` (hay suficientes y gratuitos) |
| MediaPipe LLM Inference | simple | sustituido por LiteRT-LM |

**Stack:** Kotlin 2.5, AGP 9.5, Compose BOM 2026.12, Material 3, LiteRT-LM 0.20.1, kotlinx.serialization.
Descargas con `DownloadManager` del sistema (reanuda, sobrevive al cierre). Chats como JSON en el almacenamiento privado
(cifrado en reposo por el cifrado de archivos de Android; `allowBackup=false`).

**Catálogo y recomendación por RAM**
| modelo | archivo | tamaño | RAM recomendada |
| --- | --- | --- | --- |
| Qwen3 0.6B | Qwen3-0.6B.litertlm | 0,6 GB | < 5 GB |
| Qwen2.5 1.5B | Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm | 1,6 GB | 5–6 GB |
| Gemma 4 E2B | gemma-4-E2B-it.litertlm | 2,5 GB | 6–9 GB |
| Gemma 4 E4B | gemma-4-E4B-it.litertlm | 3,5 GB | ≥ 10 GB |

Motor: intenta GPU y cae a CPU si falla.

## Ampliación (2026-12-15)

- **Voz:** dictado con el reconocedor del sistema *solo sin conexión* (si falta el paquete de idioma, se avisa; nunca cae a la nube) y lectura en voz alta con TextToSpeech.
- **Visión:** Gemma 4 E2B/E4B leen fotos (selector de fotos del sistema, reducidas a 1024 px).
- **Crear imágenes:** Stable Diffusion 1.5 con MediaPipe Image Generator (zip de 1,9 GB de `On-device/stable-diffusion-v1-5-mediapipe`). Solo móviles cuyo ABI principal es arm64 con GPU; se oculta en el resto.
- **Tablas** Markdown en las respuestas.
- **Modelos:** etiquetas y descripción de uso; se ocultan los que el teléfono no puede mover.
- **Skills:** 15 tareas de un toque (Escribir, Aprender, Día a día, Fotos, Creatividad). Con Gemma, herramientas del teléfono: fecha/hora, calculadora exacta, alarma, temporizador y evento de calendario (abren la app del sistema para que el usuario confirme).
- **Taller de prompts:** lección ("Aprende") y generador por piezas Rol/Tarea/Contexto/Formato/Tono/Ejemplo/Límites con medidor de calidad, plantillas, "Usar en el chat" y "✨ Mejorar" con el asistente experto en prompts.
- **Documentos:** PDF (texto vía `PdfRenderer` de Android 15+), Word (.docx) y texto. Se trocean y, en cada pregunta, se eligen los fragmentos relevantes con BM25 (sin modelos extra); el modelo responde solo con ellos.
- **Modo voz:** conversación manos libres (escucha → piensa → habla por frases mientras genera → vuelve a escuchar). Tocar el núcleo interrumpe; si no oye nada, espera sin bucles.

## Kylqex 1.1 (diciembre 2026)

- **Catálogo vivo y seguro** (`Sources.kt`): lista `litert-community` en Hugging Face (original) y busca en modelscope.ai cuentas oficiales de fabricantes. Solo entran familias de laboratorios conocidos (Gemma, Qwen, Phi, Llama, DeepSeek, Granite, LFM, SmolLM, Mistral, Nemotron, OLMo, MiniCPM, InternVL), nada privado, con registro, "sin censura" ni ajustes de terceros. Se elige el `.litertlm` genérico (int4 si hay). ModelScope (.ai y, si no, .cn) es espejo solo si su copia tiene la misma huella. Se renueva cada semana o a mano.
- **Hardware de cada móvil**: RAM, chip, ABI y espacio libre; se ocultan los modelos que no irán fluidos (RAM ≈ tamaño × 1,6 + 1,2 GB).
- **Verificación**: tras descargar, el móvil calcula el SHA-256 y borra el archivo si no coincide. Tras verificar, `ModelInfo` del motor dice lo que el modelo sabe hacer (visión, audio, herramientas, razonamiento, versión mínima del motor) y corrige la ficha.
- **Asistente del móvil** (`Actions.kt`): llamar, WhatsApp, eventos/recordatorios, alarmas y temporizadores. Las herramientas solo crean tarjetas; nada se ejecuta sin tocarlas. Los contactos se leen al tocar (WhatsApp usa el número del perfil de WhatsApp o el teléfono con prefijo del país de la SIM).
- **Notas de voz**: WAV 16 kHz para modelos que oyen (Gemma 4); skills de transcribir y resumir audio.
- **Perfiles Personal/Trabajo** (`Profiles.kt`): "Sobre mí" y "Cómo responder" en el prompt de sistema; en Trabajo las skills laborales van primero.
- **46 skills** con nivel mínimo de modelo, herramientas y tipo de entrada; se ordenan por lo que va bien con el modelo activo y cambian de modelo solas si hace falta.
- **Mantenimiento** (`Maintenance.kt`, WorkManager): limpieza nocturna (cachés, descargas a medias, archivos huérfanos de más de un día; nunca modelos ni chats), actualización de modelos con Wi-Fi (se descargan aparte y se sustituyen solo si la huella cuadra) y de la app desde GitHub Releases `xilefvm/ANDROID` (etiqueta `v<versionCode>` + `.apk`; Android exige la misma firma y pide confirmar).
- **Firma**: consulta la [guía de publicación](publicar-actualizaciones.md).
- **Diseño**: noche añil `#12152E`, superficies tonales sin bordes, una sola luz ámbar-coral (el núcleo y el botón principal), Bricolage Grotesque variable para títulos, alineación a la izquierda; las respuestas van sin burbuja a todo el ancho; solo el núcleo se mueve solo (gira más rápido al pensar).
