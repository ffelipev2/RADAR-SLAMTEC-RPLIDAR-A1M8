# Protocolo y mantenimiento

La implementación usa comandos documentados por SLAMTEC para el modo estándar de RPLIDAR. No carga el SDK nativo ni implementa sus modos de escaneo comprimidos.

## Apertura

1. Abre el puerto configurado a 115200 baudios, 8N1, sin control de flujo por software o hardware.
2. Solicita a Windows un búfer RX de 65536 bytes y TX de 4096 bytes cuando el backend lo permite.
3. Envía STOP, espera 120 ms y vacía la entrada para separar respuestas anteriores.
4. Consulta identificación y salud.
5. Si la salud permite operar, inicia el escaneo estándar.

| Comando | Bytes enviados | Respuesta esperada |
| --- | --- | --- |
| STOP | `A5 25` | Sin respuesta. |
| GET_INFO | `A5 50` | Descriptor de 7 bytes, tipo `04`, carga de 20 bytes. |
| GET_HEALTH | `A5 52` | Descriptor de 7 bytes, tipo `06`, carga de 3 bytes. |
| SCAN | `A5 20` | Descriptor de 7 bytes, tipo `81`, nodos repetidos de 5 bytes. |

El descriptor debe comenzar por `A5 5A`. La palabra de 32 bits siguiente contiene longitud en los 30 bits bajos y modo en los dos superiores. El último byte identifica el tipo de respuesta. La lectura de cada respuesta usa un plazo de tres segundos.

## Identificación

Los 20 bytes de GET_INFO contienen modelo, firmware menor y mayor, versión de hardware y un número de serie de 16 bytes. El demo conserva el código de modelo en hexadecimal y utiliza el número de serie para comprobar la identidad durante las reconexiones.

Para la serie A, el SDK de SLAMTEC forma el nombre `A{nibble_alto}M{nibble_bajo}`. Por tanto, `0x18` corresponde a **A1M8**. El dato `hardware = 7` es una revisión reportada por la unidad; no se usa para inventar un sufijo comercial adicional.

## Nodo estándar

Cada nodo mide cinco bytes:

| Campo | Decodificación |
| --- | --- |
| Inicio de vuelta | Bit 0 del byte 0. |
| Bit complementario | Bit 1 del byte 0; debe ser distinto del bit de inicio. |
| Calidad | Bits 2–7 del byte 0. |
| Bit de comprobación angular | Bit 0 del byte 1; debe valer 1. |
| Ángulo | `((byte1 | byte2 << 8) >> 1) / 64`, en grados. |
| Distancia | `(byte3 | byte4 << 8) / 4`, en mm. |

El parser comprueba los bits estructurales y que el ángulo sea menor a 360°. Si un candidato no cumple, descarta un byte e intenta volver a sincronizarse. Los bytes que todavía no forman un nodo completo se conservan para la siguiente lectura.

El nodo estándar no contiene un CRC que este demo pueda validar. La comprobación estructural permite recuperar alineación, pero no detecta toda corrupción posible.

## Agrupación de vueltas

La primera vuelta parcial de una conexión se descarta. Cada marca de inicio posterior cierra la vuelta anterior. Solo se incorporan puntos con distancia positiva y calidad positiva. Una vuelta reconocida puede estar vacía; eso no implica que el transporte haya fallado.

La frecuencia se estima a partir de los intervalos de recepción de hasta ocho vueltas. Es una estimación del host, afectada por la entrega de bloques USB; no es una lectura independiente del tacómetro del motor.

## Diagnósticos de transporte

El controlador cuenta bytes recibidos, nodos reconocidos, marcas de inicio de vuelta y retornos válidos. Estos contadores aparecen en los errores de recuperación y ayudan a diferenciar:

- ausencia de bytes en el puerto;
- bytes sin nodos o vueltas reconocibles;
- transmisión válida sin objetos con retorno válido.

El ajuste de lectura por bloques y búfer más amplio se introdujo tras observar que COM17 seguía enumerado, pero dejaba de entregar bytes. La prueba posterior documentada no reprodujo el corte. No se estableció una causa universal del controlador CH340 ni se modificaron drivers o la configuración de energía de Windows.

## Cambios futuros

Para añadir otro modo de escaneo, utiliza su descriptor y formato documentados; no reutilices el parser estándar con paquetes comprimidos. Cualquier cambio en la velocidad del motor o modo de adquisición necesita validación con el modelo y adaptador reales.

Mantén separadas las pruebas sin hardware y las que abren un puerto físico. Comprueba que Desconectar cancele la recuperación, que no se presenten puntos obsoletos como actuales y que el cierre libere el puerto.

## Fuentes

- [SDK oficial de SLAMTEC](https://github.com/Slamtec/rplidar_sdk)
- [Controlador del SDK y nomenclatura de modelos](https://github.com/Slamtec/rplidar_sdk/blob/master/sdk/src/sl_lidar_driver.cpp)
- [Protocolo de interfaz](https://bucket.download.slamtec.com/6fad02c42af6da33f89fbc043c5f165e2b222e0d/rplidar_interface_protocol_en.pdf)
