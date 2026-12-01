package cl.felipe.rplidar;

import java.util.ArrayList;
import java.util.List;

public final class Simulation {
    private Simulation() {}
    public static Scan scan(long now) {
        double time = now/1e9, cx = 180*Math.sin(time*.6), cy = 320, targetRadius = 65;
        List<Scan.Point> points = new ArrayList<>();
        for (int angle = 0; angle < 360; angle++) {
            double a = Math.toRadians(angle), dx = Math.sin(a), dy = Math.cos(a);
            double d = Math.min(Math.abs(dx) > .001 ? 2600/Math.abs(dx) : 1e9,
                                Math.abs(dy) > .001 ? 2200/Math.abs(dy) : 1e9);
            double projection = cx*dx+cy*dy;
            double discriminant = projection*projection-(cx*cx+cy*cy-targetRadius*targetRadius);
            if (discriminant > 0 && projection > 0) d = Math.min(d, projection-Math.sqrt(discriminant));
            points.add(new Scan.Point(angle, d+3*Math.sin(angle*7+time), 30));
        }
        return new Scan(points, 10, now);
    }
}
