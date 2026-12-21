# DualCam — App de Cámara Dual para Android (POCO X6 Pro 5G)

App nativa en **Kotlin + Jetpack Compose + CameraX 1.5.2** diseñada para grabar video y tomar fotos con **dos cámaras a la vez**, con interfaz fluida y bajo consumo de RAM.

## Características
- **Cámara dual simultánea por hardware** (`CameraX ConcurrentCamera` + `CompositionSettings` en GPU, sin copias de video en CPU).
- **Dos diseños en vivo:** Ventana flotante (**PiP**) y **Pantalla dividida (50/50)**, con botón de intercambio rápido entre cámaras.
- **Frontal + Trasera** y detección automática de **Doble Trasera** si el hardware/HyperOS expone dos lentes traseras concurrentes.
- **Foto y Video unificados:** Guarda las fotos en `Pictures/DualCam` y los videos MP4 (con audio) en `Movies/DualCam`.
- **Bajo consumo de RAM:** Usa `PreviewView` en modo `PERFORMANCE` (`SurfaceView`), `PixelCopy` para capturas sin buffers duplicados, reciclado inmediato de bitmaps y optimización **R8** en release.
- **Modo secuencial automático (Fallback):** Si el sistema restringe el acceso simultáneo para algún par de lentes, la app cambia automáticamente a captura dual secuencial sin cerrarse.

---

## Cómo instalarla en tu Xiaomi POCO X6 Pro 5G

### Opción 1: Sin instalar Android Studio (GitHub Actions — gratis)
1. Crea un repositorio nuevo en [GitHub](https://github.com/new) y sube esta carpeta `DualCamApp`.
2. Ve a la pestaña **Actions** de tu repositorio y abre el flujo **Build DualCam APK**.
3. Cuando termine (2–3 minutos), descarga el archivo **DualCam-APK** (`app-release.apk`).
4. Pasa el `.apk` a tu POCO X6 Pro (por WhatsApp, Drive, Telegram o cable USB), tócalo y acepta **"Instalar apps desconocidas"** para instalarlo.

### Opción 2: Con Android Studio + Cable USB
1. Instala **Android Studio** y abre esta carpeta (`DualCamApp`).
2. En tu POCO X6 Pro ve a **Ajustes → Acerca del teléfono → toca 7 veces "Versión de SO (HyperOS)"** para activar Opciones de desarrollador.
3. Entra a **Ajustes adicionales → Opciones de desarrollador** y activa **Depuración USB** y **Instalar vía USB**.
4. Conecta el celular por USB y presiona **Run ▶** en Android Studio.
