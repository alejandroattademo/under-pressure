# Changelog — Under Pressure

App Android para registrar la presión arterial medida con un Omron HEM-7120.
Paquete: `com.underpressure.app`. Todas las versiones están firmadas con la misma llave
(SHA-256 del certificado: `c5b41c08…e4c4`), así que cada una se instala encima de la anterior sin perder datos.

## Qué código hay en este repositorio

| Versión | Código fuente | Commit |
|---|---|---|
| 1.0 | Completo | Etiqueta `v1.0` |
| 1.1 a 1.5 | No se conservó por separado | Sus cambios están incluidos en `v1.6` |
| 1.6 | Completo, salvo dos pruebas que usaban datos personales | Etiqueta `v1.6` |

El repositorio se creó el 1 de enero de 2027 a partir del código guardado. Los commits de las versiones llevan la fecha
en que se terminó ese código. Las entradas de 1.1 a 1.5 se escribieron comparando las APK de cada versión.

---

## 1.6 — versionCode 7 — 2026-12-23

### Remedios
- Edición manual de las tomas de cualquier día hasta hoy. Cada dosis se marca como **Tomada**, **No tomada** o **Sin marcar**.
- Se abre con el botón "Editar tomas" o tocando un día en los puntos semanales de cada remedio. Tiene flechas para cambiar de día y un selector de fecha.
- Si se corrige una toma de hoy, se cancela la notificación y el recordatorio pendiente de esa dosis.
- En las tomas de hoy se ve también la hora en que se marcó cada una y cuáles quedaron como no tomadas.

### Peso (nuevo)
- Nueva pestaña **Peso**: registro en kg (acepta coma o punto), fecha, hora y nota opcional. Cada registro se puede editar o borrar.
- Gráfico de evolución de 1 mes, 3 meses, 1 año o todo el historial, con promedio, mínimo, máximo y cambio del período. El historial muestra la diferencia con el registro anterior.
- IMC y su categoría, calculados con la altura que se carga en Ajustes → Tu perfil (campo nuevo, en cm).
- El informe de la app y el PDF mensual suman una sección de peso con datos y gráfico. El resumen escrito incluye el peso del mes y lo compara con el mes anterior.
- Base de datos: nueva tabla `weights` (versión 3 del esquema).
- La navegación pasa a cinco pestañas: Registro, Remedios, Peso, Informe y Ajustes.

## 1.5 — versionCode 6 — 2026-12-17
- Nombre personalizable para compartir la app: se pide en la bienvenida y se cambia en Ajustes → Tu perfil. Aparece en el saludo, en el PDF y en el nombre del archivo exportado.
- La pestaña de alarmas pasa a llamarse **Ajustes**.
- Último intento de mejorar la lectura con la cámara: detecta el recuadro de la pantalla LCD y recorta sobre él, usa un umbral adaptativo para sombras y reflejos y limpia el ruido con operaciones morfológicas. El recuadro guía toma la proporción de la pantalla del HEM-7120. Se ajustó con una foto real del monitor.

## 1.4 — versionCode 5 — 2026-12-16
- Valores de referencia según el **Consenso Argentino de Hipertensión Arterial 2025**, en las dos APK (Pixel y universal):
  - Normal: menos de 130/80
  - Limítrofe: 130–139 / 80–89
  - HTA nivel 1: 140–159 / 90–99
  - HTA nivel 2: desde 160 / 100
  - Muy alta (alerta): desde 180 / 110
  - Promedio domiciliario elevado: desde 135/85. Es la nueva línea de referencia de los gráficos (antes 130/80)
- Reemplaza la clasificación anterior (Normal, Elevada desde 120, HTA grado 1 desde 130/80, HTA grado 2 desde 140/90 y Crisis hipertensiva por encima de 180/120).
- La explicación de cada categoría indica cuándo se trata de hipertensión sistólica aislada. El PDF cita el consenso en sus notas.

## 1.3 — versionCode 4 — 2026-12-16
- La alarma ya no abre la cámara: su botón "Abrir la app" (antes "Medir ahora") lleva a la pantalla principal.
- Pantalla horizontal y tablets: la app se adapta al girar sin reiniciarse, y en pantallas anchas usa una barra de navegación lateral.
- Compatibilidad: además de la APK para Pixel (arm64-v8a), se genera una APK universal (arm64-v8a, armeabi-v7a, x86 y x86_64) para otros Android.
- Permiso y acceso directo para excluir la app de la optimización de batería, para que las alarmas no se atrasen.

## 1.2 — versionCode 3 — 2026-12-16
- Explicación breve de cada categoría de presión (por ejemplo, HTA grado 1 o grado 2) al tocarla.
- El informe del mes suma un resumen en texto y más gráficos, incluido uno por semana, en la app y en el PDF.
- Recordatorios de medicamentos: alta de remedios con horarios, notificaciones y registro de cada toma. El informe muestra el cumplimiento. Nueva pestaña **Remedios**.

## 1.1 — versionCode 2 — 2026-12-15
- Lectura de la pantalla del Omron por posición: fila de arriba = sistólica, del medio = diastólica, de abajo = pulso. Suma un lector propio de dígitos de 7 segmentos que se combina con ML Kit.
- Animaciones y toques de juego: confeti, logros y rachas de mediciones.

## 1.0 — versionCode 1 — 2026-12-15
- Alarmas configurables de mañana y noche para medir la presión, con posponer y reprogramación después de reiniciar el teléfono.
- Lectura con la cámara de la pantalla del Omron HEM-7120 (CameraX + ML Kit). La foto no se guarda: solo se registran los valores.
- Carga manual y edición de mediciones.
- Clasificación: Normal, Elevada (desde 120), HTA grado 1 (desde 130/80), HTA grado 2 (desde 140/90) y Crisis hipertensiva (por encima de 180/120).
- Informe mensual por mes calendario en PDF, con envío a Google Drive, y exportación en CSV.
- APK solo para arm64-v8a.
