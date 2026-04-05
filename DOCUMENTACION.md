# VX Payment Listener — Documentación Técnica Completa

> **Versión:** 1.0.0 | **Fecha:** Abril 2026 | **Plataforma:** Android + Node.js + Spring Boot

---

## Índice

1. [Visión General](#1-visión-general)
2. [Arquitectura del Sistema](#2-arquitectura-del-sistema)
3. [Componentes](#3-componentes)
   - 3.1 [App Android — VX Payment Listener](#31-app-android--vx-payment-listener)
   - 3.2 [Fake Notification Hub](#32-fake-notification-hub)
   - 3.3 [Backend Spring Boot](#33-backend-spring-boot)
   - 3.4 [WhatsApp Bot (BuilderBot)](#34-whatsapp-bot-builderbot)
4. [Requisitos Previos](#4-requisitos-previos)
5. [Configuración e Inicio del Sistema](#5-configuración-e-inicio-del-sistema)
6. [API Reference](#6-api-reference)
7. [Modelo de Datos](#7-modelo-de-datos)
8. [Parsers de Notificaciones](#8-parsers-de-notificaciones)
9. [Casos de Prueba QA — End to End](#9-casos-de-prueba-qa--end-to-end)
10. [Troubleshooting](#10-troubleshooting)

---

## 1. Visión General

**VX Payment Listener** es un sistema de monitoreo de pagos en tiempo real compuesto por cuatro capas:

| Capa | Tecnología | Puerto | Rol |
|---|---|---|---|
| App Android | Kotlin / NotificationListenerService | — | Captura notificaciones de Yape, Plin y bancos |
| Fake Notification Hub | Node.js + WebSocket | **4000** | Simula pagos para pruebas, recibe y reenvía ingest |
| Backend API | Spring Boot (Java / Reactive) | **3000** | Procesa pagos y dispara notificaciones WhatsApp |
| WhatsApp Bot | BuilderBot + Baileys | **3008** | Envía mensajes al grupo de WhatsApp |

El flujo completo de un pago real o simulado es:

```
[App Yape/Plin/Banco en Android]
        │ Notificación del sistema
        ▼
[PaymentNotificationListener.kt]
        │ Parsea + POST HTTP
        ▼
[Fake Hub :4000 /api/v1/pagos/ingest]
        │ Muestra en Web UI
        │ Reenvía a Spring Boot
        ▼
[Spring Boot :3000 /api/v1/pagos/ingest]
        │ Loguea pago
        │ Llama a WhatsApp bot
        ▼
[BuilderBot :3008 /v1/pago]
        │ Formatea mensaje
        ▼
[Grupo WhatsApp "Test app"] ✅
```

---

## 2. Arquitectura del Sistema

```
┌─────────────────────────────────────────────────────────────────────┐
│                         DISPOSITIVO ANDROID                          │
│                                                                      │
│  ┌──────────────────────────────────────────────────────────────┐   │
│  │              PaymentNotificationListener                      │   │
│  │  (NotificationListenerService — corre en background 24/7)    │   │
│  │                                                              │   │
│  │   onNotificationPosted()                                     │   │
│  │       └─► YapeParser / PlinParser / BankParser               │   │
│  │               └─► PagoData (model)                          │   │
│  │                       └─► PagoSender                        │   │
│  │                             ├─► HTTP POST /api/v1/pagos/ingest│  │
│  │                             └─► WebSocket (hub msgs)        │   │
│  └──────────────────────────────────────────────────────────────┘   │
│                     ▲ adb reverse tcp:4000 tcp:4000                  │
│                     ▲ adb reverse tcp:3000 tcp:3000                  │
└─────────────────────────────────────────────────────────────────────┘
                          │ USB / WiFi ADB
          ┌───────────────┴────────────────┐
          ▼                                 ▼
┌─────────────────────┐         ┌──────────────────────┐
│  FAKE HUB :4000     │         │  SPRING BOOT :3000    │
│  (Node.js)          │ ──────► │  (Java Reactive)      │
│                     │ fetch() │                        │
│  Web UI (browser)   │         │  PagoController        │
│  WebSocket Server   │         │  WhatsAppService       │
│  REST API           │         │                        │
└─────────────────────┘         └──────────┬─────────────┘
                                            │ HTTP POST
                                            ▼
                                 ┌──────────────────────┐
                                 │  BUILDERBOT :3008     │
                                 │  (Node.js + Baileys)  │
                                 │                        │
                                 │  /v1/pago             │
                                 └──────────┬─────────────┘
                                            │ WebSocket WSS
                                            ▼
                                 ┌──────────────────────┐
                                 │  WhatsApp             │
                                 │  Grupo: "Test app"   │
                                 │  ID: 120363426053     │
                                 │      313058@g.us      │
                                 └──────────────────────┘
```

---

## 3. Componentes

### 3.1 App Android — VX Payment Listener

**Package:** `pe.vxsuite.paymentlistener`  
**Min SDK:** Android 10 (API 29)

#### Estructura de clases

| Clase | Ubicación | Responsabilidad |
|---|---|---|
| `PaymentNotificationListener` | `service/` | Servicio principal, intercepta notificaciones del sistema |
| `YapeParser` | `parser/` | Parsea notificaciones de Yape (`com.bcp.innovacxion.yapeapp`) |
| `PlinParser` | `parser/` | Parsea notificaciones de Plin (`com.plin.app`) |
| `BankParser` | `parser/` | Parsea notificaciones de BCP, BBVA, Interbank, Scotiabank |
| `PagoSender` | `network/` | Envía pagos al backend via HTTP y mantiene WebSocket con el hub |
| `PreferencesManager` | `storage/` | Gestiona configuración persistente (URL backend, deviceId, etc.) |
| `PagoLogManager` | `storage/` | Log local de pagos en SharedPreferences |
| `PagoData` | `model/` | Modelo de datos de un pago |
| `Constants` | `util/` | Constantes globales (URLs, package names, keys) |

#### Permisos requeridos

| Permiso | Motivo |
|---|---|
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Leer notificaciones de otras apps |
| `INTERNET` | Enviar pagos al backend |
| `FOREGROUND_SERVICE` | Mantenerse activo en background |
| `POST_NOTIFICATIONS` | Mostrar notificación persistente del servicio |
| `RECEIVE_BOOT_COMPLETED` | Auto-iniciar al reiniciar el dispositivo |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Evitar que el sistema duerma el servicio |

#### Configuración (SharedPreferences)

| Clave | Por defecto | Descripción |
|---|---|---|
| `backend_url` | `http://127.0.0.1:4000` | URL del backend (requiere `adb reverse`) |
| `device_id` | `android-{UUID}` | Identificador único del dispositivo (auto-generado) |
| `device_token` | `""` | Token de vinculación con el tenant |
| `tenant_id` | `tenant-demo-001` | Tenant al que pertenece el dispositivo |
| `is_linked` | `false` | Si el dispositivo está vinculado al backend |
| `monitoring_enabled` | `true` | Si el monitoreo está activo |

#### Apps monitoreadas

| App | Package Name |
|---|---|
| Yape | `com.bcp.innovacxion.yapeapp` |
| Plin | `com.plin.app` |
| BCP Móvil | `com.bcp.bcp_movil` |
| BBVA Perú | `com.bbva.peru` |
| Interbank | `pe.com.interbank.mobilebanking` |
| Scotiabank Perú | `com.scotiabank.peru` |
| Fake Yape (testing) | `com.example.fakepaymentnotificator` |

---

### 3.2 Fake Notification Hub

**Ruta:** `/fake-notification-hub/`  
**Puerto:** `4000`  
**Tecnología:** Node.js 25, Express, WebSocket (ws)

#### Funciones principales

1. **Web UI** (`GET http://localhost:4000`) — Interfaz de control para disparar pagos simulados
2. **WebSocket Server** — Mantiene conexión persistente con el Android para enviar notificaciones fake
3. **REST API** — Endpoints para disparar pagos y consultar estado
4. **Reenvío a Spring Boot** — Al recibir un ingest del Android, lo reenvía a `:3000` para que llegue a WhatsApp

#### Endpoints

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/` | Web UI de control |
| `GET` | `/api/status` | Estado actual (devices, clients, logCount) |
| `GET` | `/api/log` | Historial de notificaciones enviadas |
| `POST` | `/api/notify` | Enviar notificación personalizada al Android |
| `POST` | `/api/notify/random` | Enviar notificación aleatoria al Android |
| `POST` | `/api/v1/pagos/ingest` | Recibir pago del Android → reenvía a Spring Boot |
| `GET` | `/api/v1/pagos/ingest` | Historial de pagos ingestados |
| `POST` | `/api/v1/pagos/dispositivos/vincular` | Vincular dispositivo (stub) |

#### Patrones de notificación soportados

| Patrón | Ejemplo de texto generado |
|---|---|
| `real` | `Juan Pérez te envió un pago por S/ 50.00. El cód. de seguridad es: 672` |
| `p1` | `Juan Pérez te envió S/ 50.00` |
| `p2` | `Recibiste S/ 50.00 de Juan Pérez` |
| `p3` | `Yapeo recibido de Juan Pérez por S/ 50.00` |
| `p4` | `Juan Pérez - S/50.00` |

---

### 3.3 Backend Spring Boot

**Ruta:** `/src/`  
**Puerto:** `3000`  
**Tecnología:** Spring Boot 4.0.4, Java 25, WebFlux (Reactive)

#### Endpoints

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/api/v1/pagos/ingest` | Recibe pago, lo loguea y dispara notificación WhatsApp |

#### Configuración (`application.properties`)

```properties
spring.application.name=notificationlistener
server.port=3000
server.address=0.0.0.0

# BuilderBot WhatsApp
whatsapp.bot-url=http://localhost:3008
whatsapp.group-id=120363426053313058@g.us
```

#### Clases principales

| Clase | Responsabilidad |
|---|---|
| `PagoController` | Recibe el POST de ingest, loguea y llama a WhatsAppService |
| `WhatsAppService` | Llama al BuilderBot `/v1/pago` con los datos del pago |
| `WhatsAppConfig` | Lee la configuración `whatsapp.*` y crea el `WebClient` |
| `PagoIngestDTO` | DTO con todos los campos del pago |

#### Lógica de envío a WhatsApp

- Si `whatsapp.group-id` está vacío → log de advertencia, no envía
- Si `tipo == "debug"` → omite el envío (solo pagos reales/simulados)
- Llama a `POST http://localhost:3008/v1/pago` con los campos del pago
- Si el bot no responde → loguea error pero **no bloquea** la respuesta al Android

---

### 3.4 WhatsApp Bot (BuilderBot)

**Ruta:** `/whatsapp-builderbot/base-ts-baileys-memory/`  
**Puerto:** `3008`  
**Tecnología:** Node.js, BuilderBot, Baileys (WhatsApp Web API)  
**Proveedor:** `@builderbot/provider-baileys` versión `[2, 3000, 1035824857]`

#### Endpoints HTTP

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/v1/pago` | ⭐ Envía mensaje de pago formateado a un número o grupo |
| `POST` | `/v1/messages` | Enviar mensaje genérico |
| `POST` | `/v1/register` | Trigger del flujo de registro |
| `POST` | `/v1/samples` | Trigger del flujo de samples |
| `POST` | `/v1/blacklist` | Agregar/quitar de blacklist |
| `GET` | `/v1/blacklist/list` | Listar blacklist |
| `GET` | `/v1/grupos` | ⭐ Listar grupos de WhatsApp con sus JIDs |
| `GET` | `/` | Estado del bot (devuelve QR como PNG si no está conectado) |

#### Formato del mensaje `/v1/pago`

**Request body:**
```json
{
  "number":          "120363426053313058@g.us",
  "tipo":            "yape",
  "monto":           75.50,
  "pagador":         "Juan Pérez",
  "numeroOperacion": "YPE-672",
  "fechaHora":       1712345678000,
  "bancoOrigen":     "BCP"
}
```

**Mensaje generado en WhatsApp:**
```
💜 *Pago Yape Recibido*

💰 *Monto:* S/ 75.50
👤 *Pagador:* Juan Pérez
🔢 *Operación:* YPE-672
🏦 *Banco:* BCP
🕐 *Hora:* 04/04/2026, 19:33:10
```

#### Emojis por tipo de pago

| Tipo | Emoji | Label |
|---|---|---|
| `yape` | 💜 | Yape |
| `plin` | 💚 | Plin |
| cualquier otro | 🏦 | Transferencia |

#### Grupo configurado

| Campo | Valor |
|---|---|
| Nombre | Test app |
| JID | `120363426053313058@g.us` |
| Participantes | 3 |

---

## 4. Requisitos Previos

### Mac (servidor de desarrollo)

- Node.js **v18+** (probado con v25.8.2)
- Java **17+** (probado con Java 25)
- Gradle (incluido via wrapper `./gradlew`)
- ADB (Android Debug Bridge) — incluido en Android SDK

### Android

- Android **10+** (API 29+)
- Permiso de **"Acceso a notificaciones"** concedido a la app
- Optimización de batería **desactivada** para la app
- Conectado al Mac por **USB con depuración ADB activada**

---

## 5. Configuración e Inicio del Sistema

### Orden correcto de inicio

```
1. WhatsApp Bot   →   2. Spring Boot   →   3. Fake Hub   →   4. adb reverse   →   5. App Android
```

### Paso 1 — Iniciar el WhatsApp Bot

```bash
cd /Users/edixcarlos/IdeaProjects/notificationlistener/whatsapp-builderbot/base-ts-baileys-memory
npm run start
```

> ✅ Esperar a ver: `✅ Connected Provider`  
> Si sale el QR, escanearlo con WhatsApp → Dispositivos vinculados → Vincular dispositivo

### Paso 2 — Iniciar el Backend Spring Boot

```bash
cd /Users/edixcarlos/IdeaProjects/notificationlistener
./gradlew bootRun
```

> ✅ Esperar a ver: `Netty started on port 3000`

### Paso 3 — Iniciar el Fake Notification Hub

```bash
cd /Users/edixcarlos/IdeaProjects/notificationlistener/fake-notification-hub
node server.js
```

> ✅ Esperar a ver: `Fake Yape Notification Hub` con la URL de la Web UI

### Paso 4 — Configurar ADB Reverse (con Android conectado por USB)

```bash
# Agregar adb al PATH si no está disponible
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"

# Crear los túneles (Android → Mac)
adb reverse tcp:4000 tcp:4000   # Hub
adb reverse tcp:3000 tcp:3000   # Spring Boot
adb reverse tcp:3008 tcp:3008   # WhatsApp Bot

# Verificar que están activos
adb reverse --list
```

**Salida esperada:**
```
host-21 tcp:4000 tcp:4000
host-21 tcp:3000 tcp:3000
host-21 tcp:3008 tcp:3008
```

### Paso 5 — Verificar conexión del Android

Abrir la app en el Android. El hub debería mostrar `androidDevices: 1`:

```bash
curl http://localhost:4000/api/status
# {"androidDevices":1,"webClients":1,"logCount":0}
```

### Paso 6 — Verificar el estado global

```bash
# Hub responde
curl http://localhost:4000/api/status

# Spring Boot responde
curl -X POST http://localhost:3000/api/v1/pagos/ingest \
  -H "Content-Type: application/json" \
  -d '{"tipo":"yape","monto":1.00,"pagador":"Test QA","numeroOperacion":"OP-QA-001"}'

# Bot responde
curl http://localhost:3008/v1/grupos
```

### Ver logs en tiempo real

```bash
# Spring Boot (si levantado con > /tmp/backend.log)
tail -f /tmp/backend.log

# Hub (si levantado con > /tmp/hub.log)
tail -f /tmp/hub.log
```

---

## 6. API Reference

### 6.1 Fake Hub — POST `/api/notify`

Envía una notificación directamente al Android conectado.

```bash
curl -X POST http://localhost:4000/api/notify \
  -H "Content-Type: application/json" \
  -d '{
    "pagador": "Carlos García",
    "monto": 150.00,
    "pattern": "real",
    "codigo": "423"
  }'
```

**Respuesta:**
```json
{
  "ok": true,
  "delivered": 1,
  "androidDevices": 1,
  "title": "Recibiste un Yapeo",
  "text": "Carlos García te envió un pago por S/ 150.00. El cód. de seguridad es: 423"
}
```

### 6.2 Fake Hub — POST `/api/notify/random`

Genera y envía un pago aleatorio con nombre y monto random.

```bash
curl -X POST http://localhost:4000/api/notify/random
```

### 6.3 Fake Hub — POST `/api/v1/pagos/ingest`

Recibe un pago parseado (lo envía el Android automáticamente, también sirve para pruebas manuales).

```bash
curl -X POST http://localhost:4000/api/v1/pagos/ingest \
  -H "Content-Type: application/json" \
  -d '{
    "tipo": "yape",
    "monto": 75.50,
    "pagador": "Juan Pérez",
    "numeroOperacion": "YPE-672",
    "bancoOrigen": "BCP",
    "dispositivoId": "android-test-001",
    "tenantId": "tenant-demo-001"
  }'
```

### 6.4 Spring Boot — POST `/api/v1/pagos/ingest`

```bash
curl -X POST http://localhost:3000/api/v1/pagos/ingest \
  -H "Content-Type: application/json" \
  -H "X-Device-Id: android-test-001" \
  -H "X-Tenant-Id: tenant-demo-001" \
  -d '{
    "tipo": "yape",
    "monto": 75.50,
    "pagador": "Juan Pérez",
    "numeroOperacion": "YPE-672",
    "bancoOrigen": "BCP",
    "fechaHora": null
  }'
```

**Respuesta exitosa:**
```json
{
  "status": "ok",
  "message": "Pago recibido correctamente",
  "pagoId": "unknown",
  "totalRecibidos": 1
}
```

### 6.5 WhatsApp Bot — POST `/v1/pago`

```bash
curl -X POST http://localhost:3008/v1/pago \
  -H "Content-Type: application/json" \
  -d '{
    "number": "120363426053313058@g.us",
    "tipo": "yape",
    "monto": 75.50,
    "pagador": "Juan Pérez",
    "numeroOperacion": "YPE-672",
    "bancoOrigen": "BCP"
  }'
```

**Respuesta exitosa:**
```json
{ "ok": true, "to": "120363426053313058@g.us" }
```

### 6.6 WhatsApp Bot — GET `/v1/grupos`

Obtener todos los grupos de WhatsApp con sus JIDs.

```bash
curl http://localhost:3008/v1/grupos
```

```json
{
  "ok": true,
  "grupos": [
    { "id": "120363426053313058@g.us", "nombre": "Test app", "participantes": 3 }
  ]
}
```

---

## 7. Modelo de Datos

### PagoData (Android → Backend)

```json
{
  "id":               "uuid-v4",
  "tipo":             "yape | plin | transferencia | debug",
  "monto":            75.50,
  "pagador":          "Juan Pérez",
  "numeroOperacion":  "YPE-672",
  "telefonoPagador":  null,
  "bancoOrigen":      "BCP",
  "fechaHora":        1712345678000,
  "estado":           "recibido",
  "dispositivoId":    "android-{uuid}",
  "raw":              "texto completo de la notificación original",
  "enviado":          true
}
```

| Campo | Tipo | Requerido | Descripción |
|---|---|---|---|
| `id` | String (UUID) | ✅ | ID único generado por el Android |
| `tipo` | String | ✅ | `yape`, `plin`, `transferencia` o `debug` |
| `monto` | Double | ✅ | Monto en soles (S/) |
| `pagador` | String | ✅ | Nombre del pagador extraído de la notificación |
| `numeroOperacion` | String | ✅ | Número de operación o código generado |
| `telefonoPagador` | String? | ❌ | Teléfono del pagador (si disponible) |
| `bancoOrigen` | String? | ❌ | Banco de origen del pago |
| `fechaHora` | Long | ✅ | Timestamp en milisegundos |
| `estado` | String | ✅ | Estado del pago: `recibido` |
| `dispositivoId` | String | ✅ | ID del dispositivo Android |
| `raw` | String | ✅ | Texto completo original de la notificación |
| `enviado` | Boolean | ✅ | Si fue enviado exitosamente al backend |

---

## 8. Parsers de Notificaciones

### YapeParser

Activa para: `com.bcp.innovacxion.yapeapp` y `com.example.fakepaymentnotificator`

| Patrón | Ejemplo |
|---|---|
| `{pagador} te envió un pago por S/ {monto}. El cód. de seguridad es: {codigo}` | `Jose Aim* te envió un pago por S/ 0.1. El cód. de seguridad es: 672` |
| `{pagador} te envió S/ {monto}` | `Juan Pérez te envió S/ 150.00` |
| `Recibiste S/ {monto} de {pagador}` | `Recibiste S/ 50.00 de María García` |
| `Yapeo recibido de {pagador} por S/ {monto}` | `Yapeo recibido de Juan Pérez por S/ 200.00` |
| `{pagador} - S/{monto}` | `Juan Pérez - S/150.00` |
| Genérico: cualquier `S/ {monto}` | Fallback |

**Nota:** Yape censura nombres con `*` (ej: `Jose Aim*`). El parser lo maneja correctamente.

### PlinParser

Activa para: `com.plin.app`

| Patrón | Ejemplo |
|---|---|
| `Recibiste S/ {monto} de {pagador}` | `Recibiste S/ 75.00 de Carlos García` |
| `{pagador} te envió S/ {monto}` | `Carlos García te envió S/ 75.00 por Plin` |
| `Pago recibido de {pagador} por S/ {monto}` | `Pago recibido de Carlos García por S/ 75.00` |
| Genérico: cualquier `S/ {monto}` | Fallback |

Detecta banco automáticamente del texto: BBVA, Interbank, Scotiabank, BCP.

### BankParser

Activa para: `com.bcp.bcp_movil`, `com.bbva.peru`, `pe.com.interbank.mobilebanking`, `com.scotiabank.peru`

| Patrón | Banco | Ejemplo |
|---|---|---|
| `Se abonó S/ {monto} en tu cuenta ***{xxxx}` | BCP | `Se abonó S/ 1,500.00 en tu cuenta ***1234` |
| `Transferencia recibida S/ {monto}` | BBVA | `Transferencia recibida S/ 500.00` |
| `Depósito recibido por S/. {monto}` | Interbank | `Depósito recibido por S/. 300.00` |
| `Recibiste S/ {monto}` | Genérico | Fallback |

---

## 9. Casos de Prueba QA — End to End

### Prerrequisitos para todas las pruebas

- [ ] Bot de WhatsApp conectado (✅ Connected Provider en consola)
- [ ] Spring Boot corriendo en `:3000`
- [ ] Fake Hub corriendo en `:4000`
- [ ] `adb reverse` configurado (`:4000`, `:3000`, `:3008`)
- [ ] Android conectado con `androidDevices: 1` en el hub
- [ ] Miembro del grupo "Test app" en WhatsApp

---

### TC-01 — Pago Yape desde Web UI (flujo completo)

**Objetivo:** Verificar que un pago simulado desde la web llega al grupo de WhatsApp.  
**Tipo:** End-to-End  
**Prioridad:** Alta

**Precondiciones:** Todos los servicios levantados.

**Pasos:**
1. Abrir `http://localhost:4000` en el navegador
2. Seleccionar patrón `real`
3. Ingresar pagador: `Juan Pérez`, monto: `100.00`
4. Hacer clic en **"Enviar notificación"**

**Resultados esperados:**
- [ ] Web UI muestra ✅ `delivered: 1`
- [ ] En el Android aparece una notificación de Yape con el texto
- [ ] En log del hub: `📥 INGEST [...] tipo=yape monto=100 pagador=Juan Pérez`
- [ ] En log del hub: `↪ Spring Boot: 200 ✅ WhatsApp notificado`
- [ ] En log del Spring Boot: `PAGO RECIBIDO #N` con los datos correctos
- [ ] En log del Spring Boot: `✅ WhatsApp: pago enviado al grupo — Juan Pérez S/100.0`
- [ ] En el grupo "Test app" de WhatsApp llega el mensaje:
  ```
  💜 *Pago Yape Recibido*
  💰 *Monto:* S/ 100.00
  👤 *Pagador:* Juan Pérez
  ```

---

### TC-02 — Pago Yape Random desde Web UI

**Objetivo:** Verificar que el modo random genera pagos variados y llegan a WhatsApp.  
**Tipo:** End-to-End  
**Prioridad:** Alta

**Pasos:**
1. Abrir `http://localhost:4000`
2. Hacer clic en **"Enviar aleatorio"** (5 veces)

**Resultados esperados:**
- [ ] Cada clic genera un pago con nombre y monto diferente
- [ ] Los 5 pagos aparecen en el historial de la Web UI
- [ ] Los 5 mensajes llegan al grupo "Test app" de WhatsApp
- [ ] Los montos coinciden entre la Web UI y los mensajes de WhatsApp

---

### TC-03 — Notificación Yape real en el dispositivo

**Objetivo:** Verificar que una notificación real de Yape se captura y envía a WhatsApp.  
**Tipo:** End-to-End con dato real  
**Prioridad:** Crítica

**Pasos:**
1. Desde otro dispositivo, enviar un Yape al número configurado (mínimo S/ 0.10)
2. Esperar que llegue la notificación al Android con el listener activo

**Resultados esperados:**
- [ ] En la app Android se ve el pago en el historial con tipo `yape`
- [ ] En log del Spring Boot: `PAGO RECIBIDO` con el nombre del pagador y monto real
- [ ] En el grupo "Test app": mensaje con el monto y nombre del pagador real
- [ ] `numeroOperacion` comienza con `YPE-{código_de_seguridad}` (ej: `YPE-672`)

---

### TC-04 — Verificar formato de mensaje por tipo de pago

**Objetivo:** Confirmar que cada tipo genera el emoji y label correcto.  
**Tipo:** Unitario / Integración  
**Prioridad:** Media

**Pasos (ejecutar los 3 curls):**

```bash
# Yape
curl -X POST http://localhost:3008/v1/pago \
  -H "Content-Type: application/json" \
  -d '{"number":"120363426053313058@g.us","tipo":"yape","monto":10.00,"pagador":"QA Yape","numeroOperacion":"TC04-YPE"}'

# Plin
curl -X POST http://localhost:3008/v1/pago \
  -H "Content-Type: application/json" \
  -d '{"number":"120363426053313058@g.us","tipo":"plin","monto":20.00,"pagador":"QA Plin","numeroOperacion":"TC04-PLN"}'

# Transferencia
curl -X POST http://localhost:3008/v1/pago \
  -H "Content-Type: application/json" \
  -d '{"number":"120363426053313058@g.us","tipo":"transferencia","monto":500.00,"pagador":"Transferencia bancaria (cuenta ***1234)","bancoOrigen":"BBVA"}'
```

**Resultados esperados:**
| Tipo | Emoji esperado | Label esperado |
|---|---|---|
| `yape` | 💜 | Pago Yape Recibido |
| `plin` | 💚 | Pago Plin Recibido |
| `transferencia` | 🏦 | Pago Transferencia Recibido |

---

### TC-05 — Resiliencia: backend caído

**Objetivo:** Verificar que el hub no falla si el Spring Boot no responde.  
**Tipo:** Resiliencia  
**Prioridad:** Media

**Pasos:**
1. Detener el Spring Boot (`Ctrl+C` en su terminal)
2. Enviar un pago desde la Web UI del hub

**Resultados esperados:**
- [ ] El hub responde `{"ok":true}` al Android (no se bloquea)
- [ ] En log del hub: `↪ Spring Boot no disponible: ...`
- [ ] La Web UI muestra el pago en el historial
- [ ] WhatsApp **no recibe** el mensaje (esperado)
- [ ] Al volver a levantar el Spring Boot, los **nuevos** pagos sí llegan a WhatsApp

---

### TC-06 — Resiliencia: Android sin conexión (retry queue)

**Objetivo:** Verificar que el Android reencola pagos fallidos y los reenvía cuando reconecta.  
**Tipo:** Resiliencia  
**Prioridad:** Media

**Pasos:**
1. Desconectar el Android (quitar `adb reverse` o desconectar USB)
2. Enviar una notificación real de Yape al Android
3. Reconectar el Android y restaurar `adb reverse`
4. Esperar 5 segundos

**Resultados esperados:**
- [ ] El Android almacena el pago en la `retryQueue`
- [ ] Al reconectar, `retryPendingPagos()` procesa la cola
- [ ] El pago pendiente llega finalmente al hub y luego a WhatsApp

---

### TC-07 — Verificación de reinicio automático

**Objetivo:** Verificar que el listener se reinicia al rebotar el Android.  
**Tipo:** Estabilidad  
**Prioridad:** Baja

**Pasos:**
1. Reiniciar el dispositivo Android
2. Esperar 30 segundos
3. Verificar en el hub: `androidDevices`

**Resultados esperados:**
- [ ] `androidDevices: 1` sin necesidad de abrir la app manualmente
- [ ] `BootReceiver` registrado en el Manifest detectó el boot

---

### TC-08 — Múltiples patrones Yape

**Objetivo:** Verificar que el parser extrae datos correctamente de todos los patrones.  
**Tipo:** Unitario (parser)  
**Prioridad:** Alta

```bash
# Patrón real con código de seguridad
curl -X POST http://localhost:4000/api/notify \
  -H "Content-Type: application/json" \
  -d '{"pagador":"Jose Aim*","monto":0.10,"pattern":"real","codigo":"672"}'

# Patrón p1
curl -X POST http://localhost:4000/api/notify \
  -H "Content-Type: application/json" \
  -d '{"pagador":"María López","monto":55.00,"pattern":"p1"}'

# Patrón p2
curl -X POST http://localhost:4000/api/notify \
  -H "Content-Type: application/json" \
  -d '{"pagador":"Pedro Sánchez","monto":200.00,"pattern":"p2"}'
```

**Resultados esperados para cada patrón:**
- [ ] `tipo = "yape"` en todos los casos
- [ ] `monto` coincide con el enviado
- [ ] `pagador` coincide (o nombre recortado por censura de Yape con `*`)
- [ ] `numeroOperacion` comienza con `YPE-`
- [ ] Mensaje llega a WhatsApp con datos correctos

---

### TC-09 — Consultar lista de grupos disponibles

**Objetivo:** Verificar el endpoint de grupos para obtener JIDs.

```bash
curl http://localhost:3008/v1/grupos
```

**Resultado esperado:**
```json
{
  "ok": true,
  "grupos": [
    { "id": "120363426053313058@g.us", "nombre": "Test app", "participantes": 3 }
  ]
}
```

---

### TC-10 — Verificar timezone del mensaje en WhatsApp

**Objetivo:** Confirmar que la hora en el mensaje usa la zona horaria Lima (UTC-5).

**Pasos:**
1. Anotar la hora actual en Lima
2. Enviar un pago de prueba
3. Revisar el campo `🕐 *Hora:*` en el mensaje de WhatsApp

**Resultado esperado:**
- [ ] La hora del mensaje corresponde a la hora local de Lima (America/Lima, UTC-5), no UTC

---

## 10. Troubleshooting

### ❌ `androidDevices: 0` en el hub

**Causa:** El túnel `adb reverse` no está configurado o el Android no reconectó.

**Solución:**
```bash
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
adb devices                        # Verificar que el Android está detectado
adb reverse tcp:4000 tcp:4000     # Recrear el túnel
adb reverse --list                 # Confirmar
```
Luego reiniciar la app en el Android (o esperar hasta 5 segundos para auto-reconexión).

---

### ❌ Hub responde OK pero no llega a WhatsApp

**Causa:** Spring Boot no está corriendo o la configuración `whatsapp.group-id` está vacía.

**Diagnóstico:**
```bash
# ¿Está Spring Boot corriendo?
lsof -i :3000 | grep LISTEN

# ¿Tiene group-id configurado?
grep group-id /Users/edixcarlos/IdeaProjects/notificationlistener/src/main/resources/application.properties

# ¿Qué dice el log?
tail -20 /tmp/backend.log
```

---

### ❌ Bot WhatsApp no envía mensajes

**Causa:** El bot no está conectado, se desconectó la sesión o el JID del grupo es incorrecto.

**Diagnóstico:**
```bash
# ¿Está corriendo el bot?
lsof -i :3008 | grep LISTEN

# ¿Sigue conectado a WhatsApp?
curl http://localhost:3008/v1/grupos
# Si devuelve error → re-escanear el QR

# Verificar el JID del grupo
curl http://localhost:3008/v1/grupos | python3 -m json.tool
```

---

### ❌ Spring Boot falla al iniciar: "Port 3000 was already in use"

**Causa:** Ya hay un proceso Java corriendo en el puerto 3000.

**Solución:**
```bash
# Ver qué proceso usa el puerto
lsof -i :3000 | grep LISTEN

# Matar el proceso anterior
lsof -ti :3000 | xargs kill -9

# Luego reiniciar
./gradlew bootRun
```

---

### ❌ Parser no extrae datos (llega tipo `debug` en lugar de `yape`)

**Causa:** El texto de la notificación no coincide con ningún patrón del parser.

**Diagnóstico:** Ver el campo `raw` en el log del hub o Spring Boot para ver el texto exacto de la notificación, y compararlo con los patrones del `YapeParser`.

---

### ❌ Notificaciones de Yape real no se capturan

**Verificar:**
1. `Ajustes > Apps > Acceso especial > Acceso a notificaciones` → `VX Payment Listener` habilitado
2. En la app, el toggle de monitoreo está **activado**
3. El package `com.bcp.innovacxion.yapeapp` está en `Constants.MONITORED_PACKAGES`
4. La batería no está matando el servicio: ir a `Ajustes > Batería > VX Payment Listener` → Sin restricciones

---

*Documentación generada el 04/04/2026 — VXSuite Engineering*

