# Kylqex 1.1 — Asistente del móvil, perfiles, más skills, mantenimiento y rediseño

## Intención
Que Kylqex sirva para todo (personal y trabajo), haga tareas del móvil sin riesgos, se mantenga sola
(actualizaciones y limpieza) y tenga una UI espectacular. Sigue siendo privada: nada sale del teléfono
salvo descargas de modelos y de la propia app.

## Decisiones del usuario
- Acciones del móvil: **preparar y el usuario confirma** (tarjeta en el chat → se abre la app del sistema).
- Auto-actualizar: **modelos descargados** y **la app**; APK publicado en **GitHub Releases público**.
- Instrucciones: **perfiles Personal / Trabajo**.
- Skills de trabajo: **genéricas, para cualquier oficio**.
- UI/UX: dirección visual a mi criterio, enseñando capturas.

## Diseño
1. **Asistente del móvil** (solo modelos con herramientas: Gemma 4 E2B/E4B). Nuevas herramientas
   `call(contacto)`, `whatsapp(contacto, texto)` y `createEvent` con recordatorio; alarma y temporizador también pasan a tarjeta.
   Las herramientas no ejecutan nada: añaden una `PhoneAction` a la respuesta y devuelven "tarjeta preparada".
   Al tocar la tarjeta: se resuelve el contacto (permiso READ_CONTACTS pedido en ese momento) y se abre
   el marcador (`ACTION_DIAL`), WhatsApp con el texto (número del perfil WhatsApp del contacto, o el teléfono
   normalizado con prefijo del país de la SIM) o el calendario relleno. Fecha/hora y calculadora siguen inmediatas.
2. **Actualización de modelos**: WorkManager semanal (Wi-Fi + cargando). HEAD al archivo de Hugging Face;
   si cambia el ETag respecto al guardado, descarga `<archivo>.update`; se sustituye al abrir la app cuando el
   modelo no está cargado. La primera comprobación toma la versión instalada como referencia.
3. **Actualización de la app**: comprobación diaria de `api.github.com/repos/xilefvm/ANDROID/releases/latest`
   (etiqueta `v<versionCode>`). Si hay versión mayor, descarga el APK con Wi-Fi y muestra un aviso
   "Instalar"; Android pide confirmar (PackageInstaller). Firma con clave de release propia guardada fuera del proyecto.
4. **Limpieza nocturna**: WorkManager diario (cargando + inactivo): vacía `cacheDir`, borra `*.tmp`,
   imágenes/documentos que ya no usa ningún chat y descargas a medias. Nunca borra modelos completos.
5. **Perfiles**: Personal y Trabajo, cada uno con "Sobre mí" y "Cómo responder". Se cambian desde la barra
   superior; se añaden al prompt de sistema de todos los chats y skills. En Trabajo, las skills laborales van primero.
6. **Skills (~44)**: cada skill declara `minTier` (nivel de modelo), si usa herramientas y su entrada
   (texto, foto, documento, imagen). Modelos con `tier` 1-4. Pantalla: "Las mejores con <modelo>" arriba;
   las que necesitan otro modelo descargado se ven atenuadas y al tocarlas cambian de modelo; las imposibles
   en este móvil se ocultan.
7. **Rediseño UI/UX**: nueva identidad visual, bienvenida con saludo y accesos rápidos según modelo y perfil,
   barra de entrada flotante, animaciones de entrada, acciones por mensaje (copiar, compartir, leer, repetir),
   chats agrupados y buscables, pantalla de Ajustes (perfiles, limpieza, actualizaciones) y primer arranque guiado.

## Enfoques considerados
- Acciones directas (CALL_PHONE, escribir en el calendario) — descartado por el usuario: riesgo de errores del modelo.
- Accesibilidad para enviar WhatsApp solo — descartado: frágil, invasivo y contra las normas de Google Play.
- Catálogo remoto de modelos — no pedido.
- Clave debug como firma — descartado: no es reproducible en otro PC y su contraseña es pública.

## No-objetivos
Enviar mensajes sin confirmación, sincronizar en la nube, catálogo remoto, cuentas de usuario.

## Riesgos
- Cambiar la firma obliga a desinstalar una vez la versión anterior (se pierden chats y modelos).
- Borrar la caché diaria hace la primera carga del día unos segundos más lenta.
- Los modelos pequeños no ven las skills de acciones ni las complejas.
