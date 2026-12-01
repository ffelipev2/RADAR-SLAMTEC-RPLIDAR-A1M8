import time
import tkinter as tk
import unittest
from unittest.mock import patch
from lidar_demo import Demo
from lidar_session import run_session


class UiRecoveryTest(unittest.TestCase):
    def test_recovers_without_stale_radar_and_accepts_empty_revolutions(self):
        root = tk.Tk()
        root.withdraw()
        instances = []
        class Sensor:
            def __init__(self, port):
                self.index = len(instances)
                instances.append(self)
            def open(self):
                return dict(serial='TEST', model_hex='0x18', firmware='1.29', hardware=7,
                            health='OK', port='COM17', baud=115200)
            def scans(self, stop):
                if self.index == 0:
                    raise TimeoutError('USB interrupted for test')
                while not stop.is_set():
                    yield [], 6
                    stop.wait(.05)
            def close(self, send_stop=True):
                pass
        def session(port, stop, emit):
            return run_session(port, stop, emit, Sensor, (.3,))
        app = Demo(root, 'COM17')
        try:
            with patch('lidar_demo.run_session', session):
                app.connect()
                history = []
                deadline = time.monotonic()+2
                while time.monotonic() < deadline:
                    root.update()
                    history.append(app.mode)
                    if len(instances) == 2 and app.metrics['points'].get() == '0':
                        break
                    time.sleep(.02)
                self.assertIn('recovering', history)
                self.assertEqual(app.mode, 'live')
                self.assertEqual(app.shown_points, [])
                self.assertEqual(app.metrics['points'].get(), '0')
                self.assertEqual(app.proximity['text'], 'VUELTA SIN RETORNOS')
                self.assertEqual(app.status.get(), 'EN VIVO · SENSOR REAL')
                app.disconnect()
                app.worker.join(timeout=2)
                deadline = time.monotonic()+1
                while app.mode != 'idle' and time.monotonic() < deadline:
                    root.update()
                    time.sleep(.02)
                self.assertEqual(app.mode, 'idle')
                self.assertFalse(app.worker.is_alive())
        finally:
            app.stop.set()
            if app.worker:
                app.worker.join(timeout=2)
            app.closed = True
            root.destroy()


if __name__ == '__main__':
    unittest.main()
