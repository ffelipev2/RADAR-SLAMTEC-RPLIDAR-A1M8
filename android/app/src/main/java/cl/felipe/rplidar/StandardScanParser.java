package cl.felipe.rplidar;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Fragment-safe decoder for standard 5-byte RPLIDAR nodes. No interpolation. */
public final class StandardScanParser {
    private final byte[] pending = new byte[5];
    private int count;
    private boolean started;
    private List<Scan.Point> points = new ArrayList<>();
    private final ArrayDeque<Double> periods = new ArrayDeque<>();
    public long nodes, revolutions, discarded;
    public long lastNodeNanos, lastTurnNanos;

    public StandardScanParser(long now) { lastNodeNanos = lastTurnNanos = now; }

    public List<Scan> feed(byte[] input, int length, long now) {
        List<Scan> scans = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            pending[count++] = input[i];
            if (count < 5) continue;
            int b0 = pending[0] & 255, b1 = pending[1] & 255, b2 = pending[2] & 255;
            int angleQ6 = (b1 | b2 << 8) >> 1;
            if ((b0 & 1) == ((b0 >> 1) & 1) || (b1 & 1) == 0 || angleQ6 >= 23040) {
                System.arraycopy(pending, 1, pending, 0, 4);
                count = 4; discarded++; continue;
            }
            count = 0; nodes++; lastNodeNanos = now;
            if ((b0 & 1) != 0) {
                revolutions++;
                if (started) {
                    periods.add(Math.max(.001, (now-lastTurnNanos)/1e9));
                    if (periods.size() > 8) periods.removeFirst();
                    double total = 0; for (double period : periods) total += period;
                    scans.add(new Scan(points, periods.size()/total, now));
                }
                points = new ArrayList<>(); started = true; lastTurnNanos = now;
            }
            int quality = b0 >> 2;
            double distance = ((pending[3] & 255) | (pending[4] & 255) << 8)/4.0;
            if (quality > 0 && distance > 0 && started)
                points.add(new Scan.Point(angleQ6/64.0, distance, quality));
        }
        return scans;
    }
}
