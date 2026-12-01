import threading
import unittest
from unittest.mock import patch
from lidar_driver import RPLidar, DeviceHealthError
from lidar_session import run_session
from test_driver import packet


class StreamTests(unittest.TestCase):
    def test_empty_revolutions_keep_connection_alive(self):
        device = RPLidar()
        device.serial = type('Port', (), {'read': lambda self, n: packet(True, 0, 0, 0)*3})()
        scans = device.scans(threading.Event())
        points, hz = next(scans)
        self.assertEqual(points, [])
        self.assertGreater(hz, 0)
        self.assertEqual(device.stats['revolutions'], 2)
        scans.close()

    def test_failed_usb_handle_is_closed_without_another_write(self):
        class Port:
            is_open = True
            def write(self, data):
                raise AssertionError('Must not write into a failed transport')
            def close(self):
                self.is_open = False
        device = RPLidar()
        device.serial = Port()
        device.close(send_stop=False)
        self.assertFalse(device.serial.is_open)


class RecoveryTests(unittest.TestCase):
    def test_serial_failure_reopens_same_sensor_then_stops_cleanly(self):
        stop = threading.Event()
        devices, events = [], []
        class FakeLidar:
            stats = {'bytes': 50}
            def __init__(self, port):
                self.index = len(devices)
                self.port = port
                self.closed = None
                devices.append(self)
            def open(self):
                return {'serial': 'SAME-SENSOR'}
            def scans(self, stop):
                if self.index == 0:
                    raise TimeoutError('USB sin bytes')
                yield [(0, 1000, 20)], 5
                stop.set()
            def close(self, send_stop=True):
                self.closed = send_stop
        run_session('COM17', stop, lambda k,v: events.append((k,v)), FakeLidar, (0,))
        self.assertEqual([d.port for d in devices], ['COM17', 'COM17'])
        self.assertEqual([d.closed for d in devices], [False, True])
        self.assertEqual([k for k,v in events], ['info', 'retry', 'info', 'scan', 'closed'])

    def test_disconnect_during_retry_cancels_without_reopening(self):
        stop = threading.Event()
        opened, events = [], []
        class BadLidar:
            def __init__(self, port):
                opened.append(port)
            def open(self):
                raise OSError('Device unavailable')
            def close(self, send_stop=True):
                pass
        def emit(kind, value):
            events.append(kind)
            if kind == 'retry':
                stop.set()
        run_session('COM17', stop, emit, BadLidar, (10,))
        self.assertEqual(opened, ['COM17'])
        self.assertEqual(events, ['retry', 'closed'])

    def test_health_error_does_not_trigger_restarts(self):
        stop = threading.Event()
        events = []
        class BadHealth:
            def __init__(self, port):
                pass
            def open(self):
                raise DeviceHealthError('Sensor in protection mode')
            def close(self, send_stop=True):
                pass
        run_session('COM17', stop, lambda k,v: events.append(k), BadHealth, (0,))
        self.assertEqual(events, ['error', 'closed'])


if __name__ == '__main__':
    unittest.main()
