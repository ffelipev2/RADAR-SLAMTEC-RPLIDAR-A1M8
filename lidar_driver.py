"""RPLIDAR standard scan, 115200 8N1. Angles clockwise; distances in mm."""
import struct
import time
from collections import deque
import serial


class DeviceHealthError(RuntimeError):
    pass


class ScanParser:
    def __init__(self):
        self.buffer = bytearray()
        self.discarded = 0

    def feed(self, data):
        self.buffer.extend(data)
        result = []
        while len(self.buffer) >= 5:
            b = self.buffer
            angle_q6 = (b[1] | b[2] << 8) >> 1
            if (b[0] & 1) == ((b[0] >> 1) & 1) or not b[1] & 1 or angle_q6 >= 23040:
                del b[0]
                self.discarded += 1
                continue
            result.append((bool(b[0] & 1), b[0] >> 2, angle_q6 / 64, (b[3] | b[4] << 8) / 4))
            del b[:5]
        return result


class RPLidar:
    def __init__(self, port='COM17', baud=115200):
        self.serial = serial.Serial(port=None, baudrate=baud, timeout=.15, write_timeout=.5,
                                    xonxoff=False, rtscts=False, dsrdtr=False)
        self.serial.port = port
        self.serial.dtr = False
        self.parser = ScanParser()
        self.info = {}
        self.stats = dict(bytes=0, nodes=0, revolutions=0, valid_returns=0)

    def exact(self, count, timeout=3):
        end = time.monotonic() + timeout
        data = bytearray()
        while len(data) < count and time.monotonic() < end:
            data.extend(self.serial.read(count-len(data)))
        if len(data) != count:
            raise TimeoutError('El LiDAR no responde. Revisa USB, alimentación y puerto.')
        return bytes(data)

    def request(self, command, size, kind, mode=0):
        self.serial.write(bytes([0xa5, command]))
        descriptor = self.exact(7)
        length_mode = struct.unpack('<I', descriptor[2:6])[0]
        if descriptor[:2] != b'\xa5\x5a' or length_mode & 0x3fffffff != size or length_mode >> 30 != mode or descriptor[6] != kind:
            raise RuntimeError('Respuesta inesperada del LiDAR: ' + descriptor.hex(' '))
        return self.exact(size) if mode == 0 else None

    def open(self):
        try:
            self.serial.open()
            # Read in blocks and give Windows room for a delayed UI/USB transfer.
            if hasattr(self.serial, 'set_buffer_size'):
                self.serial.set_buffer_size(rx_size=65536, tx_size=4096)
            self.serial.write(b'\xa5\x25')
            time.sleep(.12)
            self.serial.reset_input_buffer()
            info = self.request(0x50, 20, 0x04)
            health = self.request(0x52, 3, 0x06)
            self.info = dict(model_hex=f'0x{info[0]:02X}', firmware=f'{info[2]}.{info[1]}',
                             hardware=info[3], serial=info[4:].hex().upper(),
                             health=['OK', 'Advertencia', 'Error'][min(health[0], 2)],
                             health_code=int.from_bytes(health[1:], 'little'),
                             port=self.serial.port, baud=self.serial.baudrate)
            if health[0] >= 2:
                raise DeviceHealthError(f'El sensor reporta un error de salud: {self.info["health_code"]}')
            self.request(0x20, 5, 0x81, 1)
            return self.info
        except Exception:
            self.close(send_stop=False)
            raise

    def scans(self, stop):
        points, started, begin = [], False, time.monotonic()
        last_node = last_byte = begin
        received = False
        periods = deque(maxlen=8)
        while not stop.is_set():
            data = self.serial.read(1024)
            if data:
                self.stats['bytes'] += len(data)
                last_byte = time.monotonic()
            for new, quality, angle, distance in self.parser.feed(data):
                self.stats['nodes'] += 1
                last_node = time.monotonic()
                if new:
                    now = time.monotonic()
                    self.stats['revolutions'] += 1
                    if started:
                        received = True
                        periods.append(max(.001, now-begin))
                        yield points, len(periods)/sum(periods)
                    points, started, begin = [], True, now
                if quality > 0 and distance > 0:
                    self.stats['valid_returns'] += 1
                    points.append((angle, distance, quality))
            now = time.monotonic()
            limit = 5 if received else 12
            if now-last_node > limit or now-begin > 12:
                state = 'sin bytes desde el puerto USB' if now-last_byte > 5 else 'bytes recibidos sin vueltas reconocibles'
                raise TimeoutError(f'Interrupción de comunicación: {state}. Estadísticas: {self.stats}')

    def close(self, send_stop=True):
        if self.serial.is_open:
            try:
                # Never write STOP into an unresponsive USB handle: some CH340
                # drivers can block well beyond the configured write timeout.
                if send_stop:
                    self.serial.write(b'\xa5\x25')
                    time.sleep(.05)
                    self.serial.dtr = True
            except (serial.SerialException, OSError):
                pass
            finally:
                self.serial.close()
