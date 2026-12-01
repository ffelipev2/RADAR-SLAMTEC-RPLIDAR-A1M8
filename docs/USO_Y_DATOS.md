# Uso y formato de datos

## Demostración con hardware

1. Conecta el adaptador USB y comprueba el puerto COM de Windows.
2. Apoya el sensor horizontalmente, mantén libre el giro y abre la aplicación.
3. Selecciona el puerto y pulsa **Conectar LiDAR**.
4. Espera **EN VIVO · SENSOR REAL** y mueve un objeto que atraviese el plano de escaneo.
5. Usa **Pausar vista** para examinar una vuelta y **Guardar CSV + imagen** para exportarla.
6. Pulsa **Desconectar** antes de utilizar otro programa sobre ese puerto.

La aplicación consulta la salud antes de escanear. No envía órdenes para borrar errores de protección del sensor.

## Vista general y detalle cercano

El radio visible inicial es **6 m**, medido desde el centro del radar hasta su borde. No es el diámetro del área ni una medición del alcance máximo del sensor.

**Detalle cercano** selecciona 50 cm de radio. También se pueden elegir 25 cm, 75 cm o 1 m. En estas escalas, los anillos se rotulan en centímetros, los retornos se dibujan más pequeños y el pie indica la escala gráfica en mm por píxel. Esa escala indica cómo se dibuja la imagen, no la precisión de la medición.

Para volver al detalle anterior, selecciona **6** en **Radio visible · metros**. Los valores 1, 2 y 3 m proporcionan ampliaciones intermedias.

Las distancias inferiores a 1 m se muestran redondeadas a milímetros; las demás se muestran en metros con dos decimales. Cambiar la unidad no cambia los datos adquiridos ni garantiza exactitud milimétrica. El CSV conserva la distancia decodificada en mm.

## Color y proximidad

- Verde: retorno válido fuera del umbral de proximidad.
- Rojo: retorno válido dentro del umbral.
- Marcador central y flecha: origen y dirección superior de la vista.

El indicador de distancia mínima considera toda la vuelta válida, incluso puntos que no caben en el radio seleccionado. No ver un punto no equivale a confirmar que el espacio esté libre.

## Pausa y pérdida de datos

Pausar congela los puntos y la frecuencia mostrada, mientras el hilo de adquisición sigue leyendo. La captura utiliza la vuelta congelada y marca `paused: true`. La pausa no conserva indefinidamente una lectura tras una pérdida del enlace: al quedar obsoleta o comenzar una recuperación, se borra la vista.

## Sistema de coordenadas

El ángulo original aumenta en sentido horario; **0° se dibuja arriba**. El giro de la vista se suma al ángulo original:

```text
ángulo_vista = (ángulo_sensor + giro) módulo 360
x_derecha_mm = distancia_mm × sen(ángulo_vista)
y_adelante_mm = distancia_mm × cos(ángulo_vista)
```

Los ejes exportados son relativos al LiDAR y al giro elegido; no son coordenadas globales de una habitación. En el dibujo, Y de pantalla crece hacia abajo, por lo que se invierte el signo al proyectar el eje hacia adelante.

## Archivos de captura

Se guardan junto al script, en `capturas/`. El nombre base incorpora fecha, hora y microsegundos de la captura:

```text
LIDAR_YYYYMMDD_HHMMSS_microsegundos.csv
LIDAR_YYYYMMDD_HHMMSS_microsegundos.png
LIDAR_YYYYMMDD_HHMMSS_microsegundos.json
```

En simulación, el prefijo es `SIMULACION_`. Los tres archivos comparten nombre base.

### CSV

Codificación UTF-8 con BOM, separador coma y encabezado:

| Campo | Significado |
| --- | --- |
| `angle_sensor_deg` | Ángulo original del nodo, en grados. |
| `distance_mm` | Distancia decodificada, en milímetros. |
| `quality` | Calidad indicada por el nodo, entre 0 y 63; solo se publican valores positivos. |
| `angle_view_deg` | Ángulo original más el giro seleccionado, normalizado a 0–360°. |
| `x_right_mm` | Coordenada horizontal positiva hacia la derecha; redondeada a tres decimales. |
| `y_forward_mm` | Coordenada positiva hacia adelante; redondeada a tres decimales. |

Los decimales de coordenadas expresan el cálculo numérico, no una promesa de precisión física.

### PNG

Contiene la imagen del radar mostrado, sus puntos, escala y rótulos. No incluye una captura completa de la ventana ni el panel lateral. El tamaño depende del área de dibujo disponible.

### JSON

| Campo | Contenido |
| --- | --- |
| `timestamp` | Fecha y hora de la captura en ISO 8601 con zona horaria. |
| `source` | `live` para sensor real o `simulation` para datos generados. |
| `paused` | Si la vista estaba congelada. |
| `sensor` | Identificación obtenida del dispositivo; vacío en simulación. |
| `view_radius_m` | Radio visible en metros. |
| `rotation_deg` | Giro de la vista. |
| `threshold_m` | Umbral de proximidad. |
| `points` | Cantidad de retornos en la vuelta guardada. |
| `hz` | Frecuencia estimada asociada a esa vuelta. |
| `scan_age_seconds` | Antigüedad de la vuelta mostrada al capturar. |

`timestamp` corresponde al guardado, no a un reloj interno del láser. `scan_age_seconds` permite distinguir una captura reciente de una vista pausada.

## Diagnóstico CLI

`--probe --seconds N` consulta el sensor y recibe vueltas durante aproximadamente N segundos desde el inicio del escaneo. El establecimiento del enlace y el cierre agregan tiempo adicional. La duración no constituye un límite duro si el controlador del sistema operativo se bloquea.

El diagnóstico no utiliza la recuperación de la interfaz: informa el fallo y finaliza si se corta la lectura. Guarda un JSON de resumen y la última vuelta a CSV. Si esa última vuelta no contiene retornos válidos, los extremos de distancia se guardan como `null` y el CSV contiene solo el encabezado.
