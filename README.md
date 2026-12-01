# RADAR · SLAMTEC RPLIDAR A1M8

Demo de escritorio en Python y aplicación nativa Android para visualizar en tiempo real el escaneo de un **SLAMTEC RPLIDAR A1M8** conectado por USB. Incluyen una vista polar de 360°, indicadores de proximidad, zoom para objetos cercanos, captura de datos y recuperación de la conexión.

## Versión Android · Lenovo Tab P11

La carpeta **[android/](android/README.md)** contiene la app nativa para Android 8.0 o posterior, con conexión directa por **USB OTG y CH340**, sin PC intermediario. Adapta la vista a tablet y teléfono e incluye simulación, pausa, zoom cercano y exportación de CSV, PNG y JSON dentro de un ZIP.

Consulta [instalación, conexión OTG y compilación Android](android/README.md). El APK de depuración se genera con Gradle. El usuario confirmó la recepción de datos del LiDAR real con la versión Android **1.0.1** en una **Lenovo Tab P11** el **1 de diciembre de 2026**. La prueba de estabilidad de Windows descrita más abajo corresponde al demo de escritorio y no mide la duración de esa sesión Android.

Las instrucciones siguientes corresponden al demo de **Windows/Python**.

El nombre «radar» describe la vista de la aplicación: el dispositivo utiliza un láser. El demo muestra el plano de escaneo actual; **no implementa SLAM, localización ni un mapa acumulado**.

## Funciones

- Lectura del sensor real mediante el protocolo estándar de RPLIDAR a **115200 baudios, 8N1**.
- Indicadores de distancia mínima, puntos válidos por vuelta y vueltas por segundo.
- Umbral de proximidad configurable: los retornos interiores aparecen en rojo.
- Radio visible de **0,25; 0,5; 0,75; 1; 2; 3; 6 o 12 metros** y giro de la vista.
- Botón **Detalle cercano**, que selecciona un radio de 50 cm; anillos en centímetros en las escalas de hasta 1 m.
- Distancias menores a 1 m mostradas en milímetros y puntos más pequeños en la vista cercana.
- Pausa de la visualización mientras continúa la adquisición.
- Exportación de una vuelta a **CSV + PNG + JSON**.
- Modo de simulación identificado explícitamente y sin acceso al puerto serial.
- Reconexión automática, comprobación de identidad del sensor y cancelación con **Desconectar**.

El zoom y las unidades de la pantalla conservan los datos originales: no interpolan puntos ni aumentan la precisión física del sensor.

## Hardware verificado

| Elemento | Valor observado |
| --- | --- |
| Sensor | SLAMTEC RPLIDAR A1M8 |
| Código de modelo | `0x18` |
| Firmware | `1.29` |
| Revisión de hardware | `7` |
| Estado de salud | `OK` |
| Adaptador USB a serial | CH340 |
| Puerto usado en el desarrollo | `COM17` |
| Comunicación | 115200 baudios, 8 bits, sin paridad, 1 bit de parada |

El puerto COM puede cambiar entre equipos. CH340 identifica al adaptador USB a serial, no al modelo del LiDAR. El código `0x18` se interpreta como A1M8 siguiendo la nomenclatura del [SDK oficial de SLAMTEC](https://github.com/Slamtec/rplidar_sdk/blob/master/sdk/src/sl_lidar_driver.cpp).

La ficha de la familia A1 indica una distancia mínima nominal de **15 cm**. La escala de dibujo no modifica ese límite ni garantiza detección dentro de él. Consulta la [ficha del fabricante](https://www.slamtec.com/en/lidar/a1spec) para las especificaciones del sensor.

## Requisitos

- Windows con el controlador del adaptador USB a serial instalado y el puerto visible en el Administrador de dispositivos.
- Python **3.10 o posterior**, con Tkinter. La versión usada para verificar el proyecto fue Python 3.10.8.
- Dependencias de `requirements.txt`: **pyserial** y **Pillow**.
- LiDAR alimentado, apoyado horizontalmente y con espacio para girar. Puedes utilizar la simulación sin hardware.

La aplicación trabaja localmente y no necesita Internet durante el uso. La instalación inicial de dependencias puede requerir conexión.

## Instalación

En PowerShell, clona el repositorio y crea un entorno virtual:

```powershell
git clone https://github.com/ffelipev2/RADAR-SLAMTEC-RPLIDAR-A1M8.git
cd RADAR-SLAMTEC-RPLIDAR-A1M8
py -3.10 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

Si usas otra versión compatible, reemplaza `py -3.10` por el intérprete que tengas instalado.

## Inicio rápido

Con el entorno virtual anterior:

```powershell
.\.venv\Scripts\python.exe lidar_demo.py --port COM17 --connect
```

Para abrir la interfaz sin conectar automáticamente:

```powershell
.\.venv\Scripts\python.exe lidar_demo.py
```

Selecciona o escribe tu puerto en **PUERTO**, pulsa **Conectar LiDAR** y espera **EN VIVO · SENSOR REAL**. Para probar sin sensor, pulsa **Simulación**.

### Inicio por doble clic

`INICIAR_DEMO.cmd` inicia la aplicación y conecta a `COM17`. Este lanzador está preparado para una instalación de Python 3.10 en:

```text
%LOCALAPPDATA%\Programs\Python\Python310\python.exe
```

Comprueba las dependencias antes de iniciar. Si tu Python está en otra ubicación o usas un entorno virtual, utiliza los comandos de ejecución manual anteriores. El lanzador no instala dependencias automáticamente.

## Controles

| Control | Uso |
| --- | --- |
| Conectar LiDAR | Consulta identificación y salud e inicia el escaneo real. |
| Desconectar | Cancela lecturas y reintentos; libera el puerto. |
| Simulación | Dibuja una habitación y un objeto móvil con datos sintéticos. |
| Pausar vista / barra espaciadora | Congela el dibujo; la lectura del sensor sigue activa. |
| Detalle cercano | Selecciona un radio de 50 cm. |
| Radio visible · metros | Cambia el zoom. Elige **6** para volver a la vista general inicial. |
| Giro de la vista · grados | Rota el dibujo 0°, 90°, 180° o 270°. |
| Umbral de proximidad · metros | Colorea en rojo los retornos dentro del umbral. |
| Guardar CSV + imagen | Guarda la vuelta mostrada y sus metadatos en `capturas/`. |

La distancia mínima se calcula sobre todos los retornos válidos de la vuelta, incluso si alguno queda fuera del radio visible. Es un indicador del demo, no un sistema de seguridad ni una garantía de espacio libre.

## Capturas y coordenadas

Cada captura genera tres archivos con el mismo nombre base:

- **CSV:** ángulo original, distancia en mm, calidad, ángulo girado y coordenadas cartesianas.
- **PNG:** radar mostrado en pantalla.
- **JSON:** fecha, origen real o simulado, identificación del sensor, radio, giro, umbral, frecuencia, pausa y antigüedad de la vuelta.

Los nombres empiezan con `LIDAR_` para lecturas reales y `SIMULACION_` para datos sintéticos. Una captura pausada exporta la vuelta congelada. Los detalles de campos y ejes están en [docs/USO_Y_DATOS.md](docs/USO_Y_DATOS.md).

## Recuperación del enlace

La lectura usa bloques de 1024 bytes y solicita un búfer de recepción de 64 KiB en Windows. Si se interrumpe la comunicación, la aplicación borra los datos viejos, muestra **RECONECTANDO** e intenta abrir el mismo puerto con esperas de 1, 2, 4 y hasta 8 segundos.

**Desconectar** cancela los reintentos. Una vuelta reconocida sin retornos válidos se muestra como cero puntos y no provoca una desconexión. Un error de salud del sensor detiene la recuperación automática. Si Windows asigna otro COM, cancela la recuperación y selecciona el nuevo puerto.

## Pruebas

Pruebas automáticas, sin LiDAR físico:

```powershell
.\.venv\Scripts\python.exe -m unittest discover -v -p "test_*.py"
```

La prueba de interfaz necesita un escritorio con Tk disponible; crea una ventana oculta y usa un sensor simulado mediante dobles de prueba.

Diagnóstico con el sensor real, sin interfaz:

```powershell
.\.venv\Scripts\python.exe lidar_demo.py --port COM17 --probe --seconds 5
```

Este diagnóstico necesita acceso exclusivo al puerto. Guarda `capturas/diagnostico.json` y `capturas/prueba_real.csv`, y detiene el sensor al finalizar. Esos dos archivos se reemplazan en cada ejecución.

Durante el desarrollo, el **1 de diciembre de 2026**, se completó una prueba de **180,16 s**, con **1177 vueltas y 124450 retornos válidos**, sin reintentos. Es una observación del equipo probado, no una garantía de estabilidad para cualquier adaptador o cable. Más información en [docs/PRUEBAS.md](docs/PRUEBAS.md).

## Solución de problemas

| Síntoma | Acción |
| --- | --- |
| No aparece el puerto | Revisa conexión, alimentación y controlador CH340 en el Administrador de dispositivos. |
| Acceso denegado | Cierra otros programas o ventanas del demo que utilicen el mismo COM. |
| El motor gira, pero no llegan puntos | Comprueba el estado del enlace y `lidar_demo.log`; el giro no demuestra que el USB esté transmitiendo. |
| RECONECTANDO permanece en pantalla | Verifica que el dispositivo conserve el mismo COM. Prueba otro cable de datos corto o un puerto USB directo. |
| Cero puntos con enlace activo | Puede no haber retornos válidos en esa vuelta. Revisa distancia, superficies y orientación del plano de escaneo. |
| No se ve un objeto cercano | Selecciona 0,25–1 m de radio y verifica que el objeto atraviese el plano del láser y esté dentro del rango del sensor. |
| Quiero volver a la vista original | Selecciona **6** en Radio visible · metros. |
| El lanzador no encuentra Python | Ejecuta el script con tu intérprete o con el entorno virtual documentado arriba. |

## Estructura y documentación

```text
lidar_demo.py         Interfaz, radar, simulación, captura y diagnóstico CLI
lidar_driver.py       Puerto serial y decodificación del protocolo estándar
lidar_session.py      Sesión de lectura y recuperación automática
INICIAR_DEMO.cmd      Lanzador Windows para la instalación local de Python 3.10
requirements.txt     Dependencias de ejecución
test_driver.py       Pruebas del decodificador
test_recovery.py     Pruebas de transporte y recuperación
test_ui_recovery.py  Prueba de estados y recuperación de la interfaz
docs/                Documentación de arquitectura, uso, protocolo y pruebas
android/             Aplicación Android nativa, Gradle Wrapper y pruebas
```

- [Arquitectura y flujo de datos](docs/ARQUITECTURA.md)
- [Uso, capturas y coordenadas](docs/USO_Y_DATOS.md)
- [Protocolo y mantenimiento](docs/PROTOCOLO.md)
- [Pruebas y validación](docs/PRUEBAS.md)

Los registros, capturas, respaldos, entornos virtuales y archivos temporales se excluyen mediante `.gitignore`. Los JSON de diagnóstico pueden contener el número de serie de la unidad; revisa su contenido antes de compartirlos.

## Referencias

- [SLAMTEC: RPLIDAR A1](https://www.slamtec.com/en/lidar/a1spec)
- [SLAMTEC: SDK de RPLIDAR](https://github.com/Slamtec/rplidar_sdk)
- [SLAMTEC: soporte y documentación](https://www.slamtec.com/en/support)
- [Protocolo de interfaz RPLIDAR](https://bucket.download.slamtec.com/6fad02c42af6da33f89fbc043c5f165e2b222e0d/rplidar_interface_protocol_en.pdf)

Demo independiente, sin afiliación con SLAMTEC ni Hiwonder. Las condiciones de uso y redistribución de las dependencias corresponden a sus respectivos proyectos. Este repositorio no establece una licencia de distribución propia.
