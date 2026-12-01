"""Serial recovery loop shared by the desktop app and endurance checks."""
import logging
import time
from lidar_driver import RPLidar, DeviceHealthError


def run_session(port, stop, emit, factory=RPLidar, retry_delays=(1, 2, 4, 8)):
    failures = 0
    expected_serial = None
    reconnects = 0
    try:
        while not stop.is_set():
            lidar = None
            normal_close = False
            delay = None
            try:
                lidar = factory(port)
                info = lidar.open()
                if stop.is_set():
                    normal_close = True
                    break
                if expected_serial and info.get('serial') != expected_serial:
                    raise DeviceHealthError('El dispositivo del puerto cambió. Desconecta y selecciona el LiDAR correcto.')
                expected_serial = info.get('serial')
                emit('info', info)
                for points, hz in lidar.scans(stop):
                    if stop.is_set():
                        break
                    failures = 0
                    emit('scan', (points, hz, time.monotonic()))
                normal_close = True
                if not stop.is_set():
                    raise RuntimeError('La lectura del sensor terminó inesperadamente.')
            except DeviceHealthError as error:
                logging.error('Estado del sensor: %s', error)
                emit('error', str(error))
                break
            except Exception as error:
                if stop.is_set():
                    break
                failures += 1
                reconnects += 1
                delay = retry_delays[min(failures-1, len(retry_delays)-1)]
                diagnostics = dict(reason=str(error), attempt=reconnects, wait=delay,
                                   stats=getattr(lidar, 'stats', {}), port=port)
                logging.warning('Recuperación del enlace: %s', diagnostics)
                emit('retry', diagnostics)
            finally:
                if lidar is not None:
                    try:
                        lidar.close(send_stop=normal_close)
                    except Exception:
                        logging.exception('Cierre del puerto durante recuperación')
            if delay is not None and stop.wait(delay):
                break
    finally:
        emit('closed', None)
