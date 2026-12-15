# Publicar una versión de Kylqex

El paquete Android es `app.kylqex`. Android comprueba el certificado de firma y el código de versión antes de actualizar la app. Conserva una copia privada de la clave de **Felix VM** y de su configuración.

Los comandos se ejecutan desde la carpeta `Kylqex/`.

1. Aumenta `versionCode` en `app/build.gradle.kts`.
2. Configura `keystore.properties` con `storeFile`, `storeType`, `storePassword`, `keyAlias` y `keyPassword`. Usa barras `/` en la ruta de Windows.
3. Compila el APK y comprueba su certificado con `apksigner` de Android SDK Build Tools.

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
   apksigner verify --print-certs app\build\outputs\apk\release\app-release.apk
   Copy-Item app\build\outputs\apk\release\app-release.apk app\build\outputs\apk\release\Kylqex.apk
   ```

4. Publica **`Kylqex.apk`** como activo de una GitHub Release de `xilefvm/ANDROID`. La etiqueta es `v` seguida del código de versión. Para el código `3`:

   ```powershell
   gh release create v3 app\build\outputs\apk\release\Kylqex.apk --repo xilefvm/ANDROID --title "Kylqex v3"
   ```

El actualizador busca en el repositorio indicado y acepta el activo `Kylqex.apk` de una etiqueta más reciente. Android pide confirmación antes de la instalación.
