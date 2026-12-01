# Pruebas y validación

## Suite automática

Desde la raíz del repositorio, con las dependencias instaladas:

```powershell
python -m unittest discover -v -p "test_*.py"
```

Las pruebas usan `unittest`, incluido con Python. No necesitan un LiDAR conectado ni abren COM17. La prueba de interfaz sí necesita Tk y una sesión de escritorio; utiliza una ventana oculta.

| Archivo | Casos | Cobertura funcional |
| --- | --- | --- |
| `test_driver.py` | 3 | Lecturas fragmentadas, recuperación de alineación, campos y unidades, marcas de vuelta y retornos cero. |
| `test_recovery.py` | 5 | Vueltas vacías, cierre de un transporte fallido sin nueva escritura, reapertura, cancelación del reintento y error de salud. |
| `test_ui_recovery.py` | 1 | Transición de recuperación a lectura, vuelta sin retornos, estado visible y desconexión. |

Resultado verificado durante el desarrollo: **9 pruebas aprobadas**. No es una certificación de compatibilidad con todos los modelos de RPLIDAR o versiones de Windows.

## Comprobación manual de hardware

1. Cierra cualquier aplicación que use el puerto del LiDAR.
2. Ejecuta el diagnóstico:

   ```powershell
   python lidar_demo.py --port COM17 --probe --seconds 5
   ```

3. Comprueba salud, vueltas, cantidad de puntos y rango de distancias del JSON.
4. Abre el demo con `--connect` y comprueba que aparezca **EN VIVO · SENSOR REAL**.
5. Verifica zoom general y cercano, giro, pausa y exportación.
6. Comprueba que cerrar o desconectar libere el puerto para otra ejecución.

El diagnóstico CLI reemplaza sus dos archivos de salida de nombre fijo. Las capturas manuales de la interfaz usan nombres con fecha y microsegundos.

## Prueba prolongada registrada

Se realizó una lectura continua con el controlador y el supervisor de sesión el **1 de diciembre de 2026**, en el equipo de desarrollo:

| Medida | Resultado |
| --- | --- |
| Duración total | 180,16 s |
| Vueltas publicadas | 1177 |
| Retornos válidos publicados | 124450 |
| Reintentos de conexión | 0 |
| Mayor intervalo entre publicaciones, incluyendo el arranque | 1,61 s |
| Tiempo desde la última vuelta al cierre | 0,16 s |
| Modelo / firmware / hardware | A1M8 / 1.29 / 7 |
| Puerto y adaptador | COM17 / CH340 |

La prueba utilizó lectura por bloques de 1024 bytes y un búfer RX solicitado de 64 KiB. La versión anterior había dejado de recibir bytes manteniendo el puerto enumerado. La prueba posterior mostró continuidad durante ese intervalo; no demuestra ausencia de fallos en cualquier duración, equipo o cable.

También se verificaron con el sensor real la visualización, la pausa y las capturas CSV, PNG y JSON. El modo de simulación y su etiquetado se comprobaron por separado.

Los archivos crudos de esta sesión y los números de serie no se incluyen en Git. Si existen en la instalación local, permanecen en `capturas/` o en los registros ignorados.

## Cómo ampliar las pruebas

Para un cambio del decodificador, utiliza bytes de ejemplo con resultados calculados y entradas fragmentadas o dañadas. Para la recuperación, emplea dobles de transporte que fallen, vuelvan a abrirse o cambien su identidad.

Para modificaciones visuales pequeñas, revisa el render y el comportamiento del control. Ejecuta pruebas físicas adicionales si cambias comandos, velocidad serial, agrupación de vueltas o manejo del enlace; registra duración, contadores y fallos sin convertir un ensayo corto en una garantía general.
