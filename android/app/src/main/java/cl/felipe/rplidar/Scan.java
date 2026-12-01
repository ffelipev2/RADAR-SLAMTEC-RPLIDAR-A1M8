package cl.felipe.rplidar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One immutable revolution. Angles clockwise from front, distances in mm. */
public final class Scan {
    public static final class Point {
        public final double angle, distance;
        public final int quality;
        public Point(double angle, double distance, int quality) {
            this.angle = angle; this.distance = distance; this.quality = quality;
        }
    }
    public final List<Point> points;
    public final double hz;
    public final long receivedNanos;
    public Scan(List<Point> points, double hz, long receivedNanos) {
        this.points = Collections.unmodifiableList(new ArrayList<>(points));
        this.hz = hz; this.receivedNanos = receivedNanos;
    }
    public double nearest() {
        double nearest = Double.POSITIVE_INFINITY;
        for (Point p : points) nearest = Math.min(nearest, p.distance);
        return nearest;
    }
}
