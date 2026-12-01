# RPLIDAR Radar para Android

Versión nativa del demo de escritorio, preparada para conectar el **SLAMTEC RPLIDAR A1M8 mediante su adaptador CH340 y USB OTG**, sin PC intermediario.

La interfaz se adapta a tablet y teléfono, en horizontal y vertical. El dispositivo validado por el usuario es una **Lenovo Tab P11**. La app requiere Android **8.0 / API 26 o posterior** y soporte USB host para usar el LiDAR real; la simulación funciona sin USB.

## Estado de validación

- APK de prueba generado con Gradle y firmado con una clave de depuración.
- Pruebas JVM del protocolo, parser, coordenadas y archivo de captura.
- Pruebas de interfaz con Robolectric y datos simulados.
- Análisis estático Android Lint.
- **Recepción de datos del LiDAR real confirmada por el usuario en una Lenovo Tab P11 con CH340 y la versión Android 1.0.1, el 1 de diciembre de 2026.** No se registró la duración de esa sesión Android. La prueba de estabilidad de tres minutos documentada en el proyecto corresponde a Windows.

La suite contiene **17 pruebas**: ocho de protocolo/exportación, cuatro de transporte USB por paquetes y cinco de interfaz. La imagen siguiente se genera durante una prueba de interfaz con datos sintéticos; no es una lectura física de la tablet.

![Vista de tablet con datos simulados](docs/assets/preview-tablet.png)

## Qué necesitas

```text
Lenovo Tab P11 (USB host)
    └── Adaptador USB-C OTG
          └── USB del adaptador CH340
                └── RPLIDAR A1M8
```

La tablet debe proporcionar alimentación suficiente al conjunto. Si el motor o la comunicación son inestables, utiliza un **hub USB alimentado compatible con OTG** y un cable de datos adecuado. La app no puede corregir una caída física de alimentación.

En Android no se utiliza el nombre `COM17`: la aplicación enumera los adaptadores CH340/CH341 por su identificación USB. Admite los pares VID/PID `1A86:7523` y `1A86:5523`, y utiliza 115200 baudios, 8N1.

## Instalación del APK

1. Copia el APK de depuración a la tablet o descarga el archivo proporcionado junto al proyecto.
2. Ábrelo con el instalador de Android. Si Android lo solicita, autoriza la instalación para la aplicación desde la que abriste el archivo.
3. Abre **RPLIDAR Radar**.
4. Puedes pulsar **Simulación** antes de conectar el hardware.

Este APK es una compilación de prueba, no una publicación de Google Play. Una distribución de producción necesita una clave de firma mantenida por el propietario del proyecto; no se incluyen claves privadas en el repositorio.

## Usar el LiDAR real

1. Conecta el LiDAR a la tablet mediante OTG.
2. Selecciona el adaptador USB mostrado por la app.
3. Pulsa **Conectar USB** y acepta el permiso del dispositivo que muestra Android.
4. Espera **EN VIVO · SENSOR REAL**.
5. Mueve un objeto que atraviese el plano del láser.

Si Android presenta la opción de abrir la app al conectar el adaptador, puedes aceptarla y después pulsar Conectar USB. La aplicación no inicia órdenes de escaneo solo por recibir una notificación de conexión.

## Controles

| Control | Función |
| --- | --- |
| Conectar USB | Solicita autorización y consulta identificación y salud antes de escanear. |
| Desconectar | Cancela la adquisición o los reintentos y libera el adaptador. |
| Simulación | Habitación y objeto móvil generados; no lee el USB. |
| Pausar vista | Congela la vuelta mostrada mientras continúa la adquisición. |
| Detalle cercano | Cambia el radio a 50 cm. |
| Radio visible | 25, 50, 75 cm; 1, 2, 3, 6 o 12 m. Elige **6 m · general** para volver a la escala inicial. |
| Giro de la vista | Rota 0°, 90°, 180° o 270° sin cambiar el ángulo original exportado. |
| Umbral de proximidad | Colorea en rojo los puntos dentro del límite elegido. |
| Guardar captura | Abre el selector de archivos de Android para guardar un ZIP con CSV, PNG y JSON. |
| Copiar diagnóstico USB | Copia versión, equipo, estado, adaptadores detectados y últimos fallos para poder compartir el diagnóstico. |

Los indicadores muestran la distancia mínima de toda la vuelta, su cantidad de retornos válidos y la frecuencia estimada. Los objetos fuera del radio visible siguen participando en la distancia mínima.

La vista cercana utiliza anillos en centímetros y marcadores pequeños. Mostrar milímetros o ampliar el dibujo **no aumenta la precisión física ni crea puntos nuevos**. El límite nominal mínimo de la familia A1 es 15 cm; consulta las especificaciones del fabricante para tu unidad.

## Capturas

El ZIP contiene tres archivos con el mismo nombre base:

- **CSV:** los mismos campos del demo de escritorio (`angle_sensor_deg`, `distance_mm`, `quality`, `angle_view_deg`, `x_right_mm`, `y_forward_mm`).
- **PNG:** imagen del radar, no una captura del panel completo.
- **JSON:** origen real/simulado, fecha, sensor, pausa, antigüedad de la vuelta y configuración de la vista.

Los nombres comienzan con `LIDAR_` o `SIMULACION_`. El contenido se congela al pulsar Guardar captura. El selector permite elegir una ubicación como Descargas; no se pide acceso general al almacenamiento.

**Al salir de la app se detiene la lectura**, también al abrir el selector de destino de una captura. La captura ya preparada se conserva durante ese guardado. Al regresar, pulsa Conectar USB o Simulación para reanudar. Esta versión no incluye un servicio de adquisición en segundo plano.

El número de serie del sensor se incluye en los metadatos de capturas reales; revisa el JSON antes de compartirlo.

## Interrupciones y ciclo de vida

- Una vuelta vacía es válida y no causa desconexión.
- Si los datos tienen más de dos segundos, el radar se limpia para no presentar una lectura vieja como actual.
- Ante un error de transporte se reabre el adaptador con esperas de 1, 2, 4 y hasta 8 segundos.
- Una reapertura verifica que el número de serie del LiDAR coincida con el de la sesión.
- Un error de salud detiene los reintentos; la app no borra protecciones del sensor.
- Si la reconexión USB requiere un permiso nuevo, pulsa Conectar USB para autorizarlo. No se repiten diálogos automáticamente.
- Rotar la tablet reconstruye la distribución sin iniciar otra conexión.
- Cambiar de aplicación o apagar la pantalla detiene la sesión. La pantalla permanece encendida durante un demo activo en primer plano.

## Corrección USB de la versión 1.0.1

Las lecturas de un puerto serial del PC no se pueden trasladar directamente a las transferencias USB de Android. Una consulta de identificación necesita un descriptor de siete bytes y veinte bytes de carga, pero esos bytes pueden llegar juntos en un paquete USB. Solicitar solo siete bytes al endpoint puede causar un desbordamiento o perder la carga que viene detrás.

`BufferedUsbTransport` solicita siempre un paquete completo del tamaño declarado por el endpoint, entrega al protocolo los bytes que pide y conserva el resto. La misma instancia alimenta después el parser del escaneo, incluyendo cualquier primer nodo recibido junto al descriptor SCAN. También evita pedir bloques USB grandes que no alcancen a completarse antes del timeout de una transmisión continua.

Las pruebas reproducen un endpoint que rechaza solicitudes demasiado pequeñas, verifican la consulta de identificación y salud y comprueban que los primeros nodos no se pierdan. Estas pruebas verifican la corrección de software. La recepción de datos en la tablet también fue confirmada por el usuario, como se registra en Estado de validación.

Si aparece RECONECTANDO, el último fallo permanece visible aunque empiece otro intento. **Copiar diagnóstico USB** incluye la etapa de conexión, bytes transmitidos/recibidos y la respuesta al último comando. Puedes pegar ese texto para distinguir un fallo al abrir el CH340 de una falta de respuesta del LiDAR. El historial es local y acotado a veinte eventos; no se envía automáticamente a ningún servidor.

## Compilar

Abre esta carpeta `android/` como proyecto en Android Studio, o utiliza su Gradle Wrapper.

Herramientas fijadas:

| Herramienta | Versión |
| --- | --- |
| Gradle | 8.13 |
| Android Gradle Plugin | 8.13.2 |
| SDK de compilación / objetivo | 35 |
| Build Tools | 36.0.0 |
| Java | 17 o compatible; compilación local comprobada con JDK 21 |
| USB serial | usb-serial-for-android 3.12.0 |
| Interfaz | Activity, widgets y Canvas nativos; AndroidX Core 1.15.0 |

En PowerShell, desde `android/`:

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

En Linux/macOS:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Instala antes las plataformas `android-35` y Build Tools `36.0.0` con el SDK Manager. El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`. La primera compilación necesita Internet para descargar las dependencias; la app instalada no requiere permiso de Internet.

## Estructura

```text
app/src/main/java/cl/felipe/rplidar/
    MainActivity.java        Permisos USB, controles, ciclo de vida y captura
    UsbLidarSession.java     Hilo USB y recuperación del enlace
    RplidarProtocol.java     Identificación, salud y comandos del sensor
    BufferedUsbTransport.java  Paquetes USB completos y bytes pendientes
    StandardScanParser.java  Nodos estándar de 5 bytes y vueltas
    RadarView.java           Dibujo polar con Canvas
    Scan.java                Vuelta inmutable
    Simulation.java          Datos sintéticos explícitos
    ScanCsv.java              Coordenadas y exportación CSV
    CaptureArchive.java      ZIP con los tres archivos de captura
app/src/test/                Pruebas de protocolo y de interfaz
```

## Límites

Se usa el mismo modo de escaneo estándar que el demo Python. No hay SLAM, control de velocidad del motor, interpolación ni modos Express/Dense/Ultra. No se necesita root. La biblioteca implementa el controlador USB en la app; no se instala el driver Windows del CH340 en Android.

La compatibilidad efectiva depende de la variante de Tab P11, su versión de Android, el cable OTG y la alimentación. Una simulación correcta no valida por sí sola el enlace físico.

## Dependencias y fuentes

- [Android USB host](https://developer.android.com/develop/connectivity/usb/host)
- [usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android/tree/3.12.0)
- [SDK del RPLIDAR](https://github.com/Slamtec/rplidar_sdk)
- [Avisos de terceros](THIRD_PARTY_NOTICES.md)
