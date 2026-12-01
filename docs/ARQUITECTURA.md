# Arquitectura

El proyecto separa el acceso al dispositivo, la continuidad de la conexión y la presentación. La interfaz utiliza Tkinter; el radar se dibuja con Pillow y se presenta con ImageTk.

## Flujo de datos

```mermaid
flowchart LR
    L[LiDAR A1M8] --> U[Adaptador CH340 / COM]
    U --> D[lidar_driver.py]
    D --> S[lidar_session.py]
    S --> Q[Cola de eventos]
    Q --> T[Hilo principal de Tkinter]
    T --> R[Radar e indicadores]
    T --> E[CSV, PNG y JSON]
    M[Generador de simulación] --> T
```

## Responsabilidades

| Componente | Responsabilidad |
| --- | --- |
| `ScanParser` | Mantener bytes incompletos entre lecturas, validar la estructura de los nodos y decodificar sus campos. |
| `RPLidar` | Abrir el puerto, consultar identificación y salud, iniciar el escaneo, agrupar vueltas y cerrar el enlace. |
| `run_session` | Mantener la lectura, comunicar interrupciones, reabrir el puerto y verificar que regrese el mismo sensor. |
| `Demo` | Gestionar controles y estados, consumir eventos, mantener la vuelta visible y producir la imagen del radar. |
| `export_scan` | Convertir una vuelta a CSV con coordenadas originales y giradas. |
| `probe` | Ejecutar un diagnóstico acotado de hardware sin abrir la interfaz. |

## Hilos y cola

La lectura real se ejecuta en un hilo de trabajo. Ese hilo no accede a los widgets: envía eventos a una cola con capacidad de **ocho elementos**. El hilo principal consume los eventos y actualiza la vista aproximadamente cada **66 ms**. Ese intervalo de dibujo no representa la frecuencia física del sensor.

Si la cola está llena, se descartan nuevas actualizaciones de escaneo. Los eventos de control pueden retirar un elemento para entrar en la cola. La memoria queda acotada y la lectura no espera a que la pantalla termine de dibujarse.

## Estados y eventos

| Evento / estado | Efecto |
| --- | --- |
| `info` | Actualiza identificación, firmware, hardware y salud. |
| `scan` | Publica una vuelta y su frecuencia estimada; activa el estado en vivo. |
| `retry` | Borra la lectura visible y muestra la causa y el intento de reconexión. |
| `error` | Muestra un fallo que detiene la sesión, como un error de salud o cambio de sensor. |
| `closed` | Libera los controles y vuelve al estado inactivo. |
| `simulation` | Genera datos sintéticos sin abrir el puerto. |

La vista deja de presentar datos como actuales cuando han pasado **dos segundos** desde la última vuelta recibida. El controlador distingue el tiempo sin nodos reconocibles, la ausencia de bytes y la ausencia de nuevas vueltas. Tras iniciar, tolera hasta doce segundos; una vez recibidas vueltas, comprueba interrupciones de nodos de cinco segundos y vueltas detenidas de doce segundos.

## Recuperación

La sesión reintenta el mismo puerto con esperas de **1, 2, 4 y 8 segundos**, manteniendo ocho segundos como máximo para fallos consecutivos. Una nueva vuelta reinicia ese contador. El número que aparece en pantalla contabiliza los intentos de recuperación de la sesión.

Cada reapertura crea un controlador y un decodificador nuevos. La identidad se compara con el número de serie leído en la primera conexión de esa sesión. Una diferencia o un error de salud detiene los reintentos.

En un cierre normal se envía STOP y se modifica DTR para detener el motor en el adaptador probado. Ante un fallo de comunicación se cierra el puerto sin intentar otra escritura STOP sobre el enlace bloqueado. El resultado físico de las señales de control depende del adaptador.

## Límites actuales

- Se presenta la última vuelta; no hay registro espacial entre vueltas ni compensación del movimiento.
- No se controla la velocidad del motor ni se implementan modos Express, Dense o Ultra.
- El zoom conserva los ángulos y distancias; no añade puntos ni mejora la exactitud física.
- La identificación del sensor se conserva durante una sesión; una conexión manual nueva inicia una identificación nueva.
- La reconexión utiliza el mismo nombre de puerto. Un cambio de COM se selecciona manualmente.
- La señal de calidad se utiliza para omitir retornos de calidad cero, no como una probabilidad calibrada.
