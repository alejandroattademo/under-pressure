# Under Pressure

App Android para registrar la presión arterial en casa, con alarmas, lectura del tensiómetro con la cámara e informes mensuales en PDF.

La hice para resolver una necesidad propia: llevar un registro ordenado de las mediciones de mi Omron HEM-7120 sin anotarlas en papel.

## Funciones

- **Mediciones:** carga manual o lectura de la pantalla con la cámara. La foto no se guarda.
- **Alarmas:** recordatorios configurables de mañana y noche.
- **Remedios:** horarios, avisos y registro de cada toma.
- **Peso:** evolución, estadísticas e IMC.
- **Informes:** resumen mensual con gráficos en PDF y exportación en CSV.

Las categorías de presión siguen el Consenso Argentino de Hipertensión Arterial 2025.

## Tecnologías

Kotlin, Jetpack Compose, Material 3, CameraX, ML Kit (reconocimiento de texto en el teléfono), SQLite y JUnit.

## Compilar

Hace falta JDK 17, el SDK de Android 36 y Gradle 8.13 o posterior. El repositorio no incluye Gradle Wrapper.

```bash
gradle testDebugUnitTest assembleDebug
```

Para una APK de producción se necesita una llave propia en `keystore/`, que no se incluye.

## Estructura

| Carpeta | Contenido |
|---|---|
| `alarm/` | Alarmas, avisos y recordatorios |
| `data/` | Modelos, base de datos y cálculos |
| `ocr/` | Lectura de la pantalla del tensiómetro |
| `report/` | PDF y CSV |
| `ui/` | Pantallas en Compose |

Están en `app/src/main/java/com/underpressure/app/`.

## Limitaciones

- La lectura con la cámara está ajustada al Omron HEM-7120 y puede fallar con sombras o reflejos. Conviene revisar los valores antes de guardarlos.
- No es un dispositivo médico ni reemplaza la consulta con un profesional.

## Cómo se hizo

La desarrollé con Claude, de Anthropic, que escribió el código. Yo definí el problema y las funciones, y pedí los cambios de cada versión.

El detalle está en [CHANGELOG.md](CHANGELOG.md).
