# WearMP3 — Ficha de Google Play Store (ES / EN)

## Archivos del paquete de publicación
- **AAB Móvil firmado (`1.0.1`, `versionCode 1002`):** `mobile/build/outputs/bundle/release/mobile-release.aab`
- **AAB Wear OS firmado (`1.0.1`, `versionCode 2002`):** `wear/build/outputs/bundle/release/wear-release.aab`
- **Icono (512×512 PNG):** `store-assets/icon_512x512.png`
- **Gráfico de funciones (1024×500 PNG):** `store-assets/feature_graphic_1024x500.png` (EN: `store-assets/en-US/feature_graphic_1024x500.png`)
- **Capturas móvil (1080×1920 PNG):**
  - ES: `store-assets/phone_01_send.png`, `store-assets/phone_02_watch.png`
  - EN: `store-assets/en-US/phone_01_send.png`, `store-assets/en-US/phone_02_watch.png`
- **Capturas Wear OS (450×450 PNG, opacas, sin marco):**
  - ES: `store-assets/wear_01_library.png`, `store-assets/wear_02_player.png`
  - EN: `store-assets/en-US/wear_01_library.png`, `store-assets/en-US/wear_02_player.png`
- **Política de privacidad (ES + EN):** `store-assets/privacy-policy.html`

> Guarda una copia segura de `upload-keystore.jks` y `keystore.properties` fuera del repositorio. Nunca los subas a Git.

## Datos básicos en Play Console
- **Nombre en el icono (launcher `app_name` en móvil y reloj):** `WearMP3`
- **Título en Google Play Store (ASO, 29/30 caracteres):** `WearMP3: Podcasts MP3 Wear OS`
- **Application ID:** `com.wearmp3.app`
- **Categoría:** Música y audio (*Music & Audio*)
- **Email de contacto:** `jcantero1998@gmail.com`
- **Anuncios:** No
- **Compras dentro de la app:** No
- **Clasificación prevista:** PEGI 3 / Everyone

---

## Ficha en Español (`es-ES`)

### Título (29/30 caracteres — ASO)
`WearMP3: Podcasts MP3 Wear OS`

### Descripción breve (78/80 caracteres)
`Envía podcasts MP3 por Wi-Fi a tu Wear OS y escúchalos corriendo sin el móvil.`

### Descripción completa
```text
WearMP3 te permite transferir tus podcasts y audios en MP3 desde el móvil a tu reloj Wear OS en segundos por Wi-Fi local y reproducirlos de forma independiente mientras sales a correr sin llevar el teléfono.

• Transferencias ultrarrápidas por Wi-Fi local
Olvídate de esperar minutos por Bluetooth. El móvil levanta un servidor HTTP temporal y seguro (con token efímero por sesión) y el reloj descarga los MP3 directamente con soporte para reanudación automática ante cortes.

• Fallback automático a Bluetooth
Si estás fuera de tu red Wi-Fi o en una red aislada, WearMP3 cambia automáticamente a transferencia por canal Bluetooth sin que pierdas la cola.

• Reproducción optimizada para correr
Reproductor basado en Media3 y Horologist con controles grandes (-15s, Play/Pausa, +30s), volumen en la corona rotatoria, acceso rápido a salida de auriculares Bluetooth, velocidad configurable (1.0x, 1.2x, 1.5x) y Audio Offload a 1.0x para máxima autonomía con GPS activo.

• Audio Focus y progreso persistente
Los avisos de ritmo de tus apps de running atenúan suavemente el audio sin cortarlo. Tu posición exacta se guarda automáticamente cada 5 segundos y al pausar, e incluye borrado automático opcional al completar el 98% del episodio.

• Privacidad 100% local
Sin cuentas, sin anuncios, sin servidores externos y sin permisos invasivos: selecciona tus MP3 con el selector del sistema o compártelos directamente desde Telegram, navegador o gestor de archivos.
```

---

## English Listing (`en-US`)

### Title (29/30 chars — ASO)
`WearMP3: Podcasts MP3 Wear OS`

### Short description (77/80 chars)
`Send MP3 podcasts over Wi-Fi to Wear OS and listen while running phone-free.`

### Full description
```text
WearMP3 transfers MP3 podcasts and audio files from your phone to your Wear OS watch in seconds over local Wi-Fi so you can run phone-free with reliable offline playback.

• Fast local Wi-Fi transfers with resume
Skip slow Bluetooth queues. Your phone runs a temporary authenticated local HTTP server with HTTP Range resume support and streams MP3s directly to your watch.

• Automatic Bluetooth fallback
When Wi-Fi is unavailable or isolated, WearMP3 automatically falls back to Bluetooth ChannelClient streaming.

• Built for running
Powered by Media3 and Horologist Media UI with big -15s / Play-Pause / +30s controls, rotary crown volume, quick Bluetooth audio output switching, 1.0x / 1.2x / 1.5x speed, and 1.0x Audio Offload for battery efficiency alongside GPS.

• Speech ducking & crash-safe resume
Running pace cues duck audio without interrupting your episode. Playback position is saved every 5 seconds in Room, with optional auto-delete at 98% completion.

• 100% private and local
No accounts, no ads, no analytics, and no cloud servers.
```
