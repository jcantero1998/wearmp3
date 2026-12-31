# WearMP3 (Android + Wear OS)

Proyecto Android nativo en Kotlin (single repo, multimódulo) para transferir podcasts y audios en MP3 desde el móvil a un reloj **Wear OS** (pensado para **Pixel Watch 4**) en segundos vía **Wi-Fi local**, y reproducirlos de forma independiente mientras sales a correr con GPS y auriculares Bluetooth activos.

- **Application ID (compartido):** `com.wearmp3.app`
- **Módulos:** `:shared`, `:mobile`, `:wear`
- **Idiomas:** Inglés (`en`, por defecto) y Español (`es`) con `locales_config.xml` y `bundle.language.enableSplit = false`
- **Versiones actuales:** `:mobile` `1.0.1` (`versionCode = 1002`), `:wear` `1.0.1` (`versionCode = 2002`)

---

## Arquitectura

| Módulo | Tipo | Responsabilidad |
|---|---|---|
| `:shared` | Android Library | DTOs `@Serializable`, rutas Data Layer (`/cmd/...`, `/state/library`, `/transfer/{id}`), capabilities (`wearmp3_mobile`, `wearmp3_wear`), `WearJson`, `HttpRangeParser`, interfaces `FileTransferEngine` y `WatchTransferReceiver`. |
| `:mobile` | Android App (Compose + M3) | Ingesta SAF (`OpenMultipleDocuments`) + `ACTION_SEND`/`ACTION_SEND_MULTIPLE`, `MediaMetadataRetriever`, micro-servidor HTTP local **Ktor CIO** con Bearer token y `Range`, plano de control Wearable, fallback `ChannelClient`, UI de 2 pestañas (**Enviar al reloj** / **En el reloj**). |
| `:wear` | Wear OS App (Compose + Horologist) | Persistencia **Room**, `MediaSessionService` + **ExoPlayer** (Audio Offload a `1.0x`, Audio Focus con ducking, guardado cada 5 s), UI **Horologist Media UI** (corona rotatoria, salida Bluetooth, `-15s` / Play-Pausa / `+30s`), pull Wi-Fi (`requestNetwork` + `bindProcessToNetwork` + OkHttp reanudable) y fallback `ChannelClient`. |

---

## Transporte híbrido

1. **Plano de control (`Wearable Data Layer`):**
   - `CapabilityClient`: descubre el reloj conectado y su `nodeId`.
   - `MessageClient`: handshake `/cmd/start_transfer`, progreso cada ~5%, cancelación, `/cmd/fallback_channel` y `/cmd/delete_episode`.
   - `DataClient`: exclusivamente JSON ligero `/state/library` (episodios, `positionMs`, `durationMs`, espacio libre vía `StatFs`). Nunca se envían binarios MP3 por `DataClient`.
2. **Plano de datos primario (Wi-Fi local HTTP pull):**
   - `:mobile` arranca un `ForegroundService` (`dataSync`) y un servidor **Ktor CIO** en puerto efímero (`port = 0`) vinculado a la IP IPv4 Wi-Fi local, con token Bearer aleatorio de sesión (`SecureRandom`).
   - Expone `GET /files/{id}` haciendo streaming directo desde `ContentResolver.openInputStream(uri)` con soporte RFC 9110 `Range: bytes=X-` (`206 Partial Content`, `Accept-Ranges: bytes`, `416`).
   - `:wear` adquiere `PARTIAL_WAKE_LOCK` (timeout de 10 min), solicita `TRANSPORT_WIFI` (timeout 12 s) y enlaza el proceso con `bindProcessToNetwork(network)` (liberando siempre en `finally`). Descarga a `filesDir/episodes/<id>.mp3.tmp`, reanuda con `Range`, valida tamaño/SHA-256, renombra atómicamente a `<id>.mp3`, actualiza Room y publica `/state/library`.
3. **Fallback automático (Bluetooth `ChannelClient`):**
   - Si Wi-Fi expira o falla HTTP, `:wear` solicita `/cmd/fallback_channel` y `:mobile` hace streaming del MP3 por `ChannelClient.openChannel(nodeId, "/transfer/<id>")`.

---

## Reproductor Wear OS para correr

- **Media3 Audio Offload:** `AUDIO_OFFLOAD_MODE_ENABLED` a `1.0x`, desactivado limpiamente a `1.2x` y `1.5x`.
- **Audio Focus / Ducking:** `USAGE_MEDIA` + `AUDIO_CONTENT_TYPE_SPEECH` con `handleAudioFocus = true`.
- **Persistencia:** Room guarda `positionMs` cada 5 s durante reproducción y en `onIsPlayingChanged(false)`, `onPlaybackStateChanged`, `onTaskRemoved` y `onDestroy`.
- **UI:** Lista con `ScalingLazyColumn` + reproductor **Horologist Media UI** con corona rotatoria para volumen, selector de salida Bluetooth, `-15s` / Play-Pausa / `+30s`, velocidad (`1.0x`/`1.2x`/`1.5x`), borrado con confirmación y auto-borrado opcional al llegar al **98%**.

---

## Stack técnico (`gradle/libs.versions.toml`)

- **Build:** Gradle `9.9.4`, AGP `9.5.3` (Kotlin integrado), Kotlin `2.5.0`, KSP `2.3.15`
- **SDK:** `compileSdk = 36`, `targetSdk = 36`, `:mobile minSdk = 26`, `:wear minSdk = 30`, preparado en runtime para `ACCESS_LOCAL_NETWORK` (`Build.VERSION.SDK_INT >= 37`)
- **Librerías:** Compose BOM `2026.05.00`, Wear Compose `1.5.0`, Horologist `0.7.15`, Room `2.8.5`, Media3 `1.11.2`, Ktor `3.6.3`, OkHttp `4.12.0`, Play Services Wearable `20.0.1`, Kotlinx Serialization `1.13.0`, Coroutines `1.11.0`, `androidx.fragment` `1.8.6`

---

## Compilación, tests y firma (PowerShell)

```powershell
# Tests unitarios (:shared, :mobile, :wear)
.\gradlew.bat :shared:testDebugUnitTest :mobile:testDebugUnitTest :wear:testDebugUnitTest

# APKs debug (misma firma debug para Data Layer)
.\gradlew.bat :mobile:assembleDebug :wear:assembleDebug

# AABs release firmados para Google Play (requiere keystore.properties y upload-keystore.jks)
.\gradlew.bat :mobile:bundleRelease :wear:bundleRelease
```

Copia `keystore.properties.example` a `keystore.properties` con tus credenciales reales (nunca subas `keystore.properties` ni `*.jks` a Git). Ambos módulos deben compartir exactamente el mismo `applicationId` y keystore de firma, pero mantener `versionCode` distintos en Play Console.

---

## Assets de Google Play Store

Ver [store-assets/play_store_listing.md](store-assets/play_store_listing.md) y [store-assets/privacy-policy.html](store-assets/privacy-policy.html).
