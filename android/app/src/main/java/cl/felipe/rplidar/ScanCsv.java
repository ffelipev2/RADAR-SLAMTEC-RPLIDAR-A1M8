package cl.felipe.rplidar;

import java.util.Locale;

public final class ScanCsv {
    private ScanCsv() {}
    public static String encode(Scan scan, int rotation) {
        StringBuilder text = new StringBuilder("\ufeffangle_sensor_deg,distance_mm,quality,angle_view_deg,x_right_mm,y_forward_mm\n");
        for (Scan.Point p : scan.points) {
            double view = (p.angle+rotation)%360;
            if (view < 0) view += 360;
            double radians = Math.toRadians(view);
            text.append(String.format(Locale.ROOT, "%.4f,%.2f,%d,%.4f,%.3f,%.3f\n",
                p.angle, p.distance, p.quality, view, p.distance*Math.sin(radians), p.distance*Math.cos(radians)));
        }
        return text.toString();
    }
}
