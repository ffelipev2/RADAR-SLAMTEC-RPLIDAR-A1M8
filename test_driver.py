import struct
import unittest
from lidar_driver import ScanParser


def packet(new, quality, angle, distance):
    return bytes([(quality << 2) | (1 if new else 2)]) + struct.pack('<HH', (int(angle*64) << 1) | 1, int(distance*4))


class ParserTests(unittest.TestCase):
    def test_partial_serial_reads_preserve_measurement_and_units(self):
        p = ScanParser()
        raw = packet(True, 15, 123.25, 1275.5)
        self.assertEqual(p.feed(raw[:2]), [])
        self.assertEqual(p.feed(raw[2:4]), [])
        self.assertEqual(p.feed(raw[4:]), [(True, 15, 123.25, 1275.5)])

    def test_invalid_sync_bits_resynchronize(self):
        p = ScanParser()
        expected = (False, 31, 12.5, 4321.25)
        self.assertEqual(p.feed(b'\x00\x00\x00'+packet(False, 31, 12.5, 4321.25)), [expected])
        self.assertEqual(p.discarded, 3)

    def test_multiple_revolutions_and_zero_returns(self):
        p = ScanParser()
        samples = [(True, 10, 0., 250.), (False, 0, 180., 0.), (True, 20, 1., 1000.)]
        raw = b''.join(packet(*sample) for sample in samples)
        output = []
        for byte in raw:
            output.extend(p.feed(bytes([byte])))
        self.assertEqual(output, samples)


if __name__ == '__main__':
    unittest.main()
