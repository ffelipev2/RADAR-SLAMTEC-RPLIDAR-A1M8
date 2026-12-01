package cl.felipe.rplidar;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Protocol layer shared by USB transport and deterministic JVM tests. */
public final class RplidarProtocol {
    public interface Transport {
        int read(byte[] buffer, int timeoutMs) throws IOException;
        void write(byte[] buffer, int timeoutMs) throws IOException;
    }
    public static final class SensorFault extends IOException {
        public SensorFault(String message) { super(message); }
    }
    public static final class Info {
        public final int model, hardware, health, healthCode;
        public final String firmware, serial;
        Info(byte[] info, byte[] state) {
            model = info[0] & 255; firmware = (info[2] & 255)+"."+(info[1] & 255);
            hardware = info[3] & 255; health = state[0] & 255;
            healthCode = (state[1] & 255) | (state[2] & 255) << 8;
            StringBuilder number = new StringBuilder();
            for (int i = 4; i < 20; i++) number.append(String.format(Locale.ROOT, "%02X", info[i] & 255));
            serial = number.toString();
        }
        public String modelName() { return "A"+(model >> 4)+"M"+(model & 15); }
    }
    private final Transport transport;
    private final BooleanSupplier active;
    private String stage="inicio";
    public RplidarProtocol(Transport transport, BooleanSupplier active) {
        this.transport = transport; this.active = active;
    }
    private byte[] exact(int count) throws IOException {
        byte[] result = new byte[count]; int offset = 0;
        long deadline = System.nanoTime()+3_000_000_000L;
        while (offset < count && System.nanoTime() < deadline) {
            if (!active.getAsBoolean()) throw new InterruptedIOException("Lectura cancelada");
            byte[] chunk = new byte[count-offset];
            int read = transport.read(chunk, 200);
            if (read > 0) { System.arraycopy(chunk, 0, result, offset, read); offset += read; }
        }
        if (offset != count) throw new IOException(stage+": recibidos "+offset+"/"+count+" bytes antes del timeout");
        return result;
    }
    private byte[] request(int command, int size, int type, int mode) throws IOException {
        stage=command==0x50?"GET_INFO":command==0x52?"GET_HEALTH":command==0x20?"SCAN":"comando "+command;
        transport.write(new byte[]{(byte) 0xA5, (byte) command}, 500);
        byte[] d = exact(7);
        long lengthMode = (d[2] & 255L) | (d[3] & 255L) << 8 | (d[4] & 255L) << 16 | (d[5] & 255L) << 24;
        if ((d[0] & 255) != 0xA5 || (d[1] & 255) != 0x5A ||
            (lengthMode & 0x3fffffffL) != size || lengthMode >>> 30 != mode || (d[6] & 255) != type)
            throw new IOException(stage+": descriptor RPLIDAR inesperado ("+hex(d)+")");
        return mode == 0 ? exact(size) : new byte[0];
    }
    public Info begin() throws IOException, InterruptedException {
        stage="STOP / limpieza de entrada";
        transport.write(new byte[]{(byte) 0xA5, 0x25}, 500);
        Thread.sleep(120);
        byte[] drain = new byte[4096];
        long deadline = System.nanoTime()+300_000_000L;
        while (System.nanoTime() < deadline && transport.read(drain, 30) > 0) {
            if (!active.getAsBoolean()) throw new InterruptedIOException("Conexión cancelada");
        }
        byte[] data = request(0x50, 20, 0x04, 0);
        Info info = new Info(data, request(0x52, 3, 0x06, 0));
        if (info.health >= 2) throw new SensorFault("Error de salud del sensor: "+info.healthCode);
        if ((info.model >> 4) < 1 || (info.model >> 4) > 3)
            throw new SensorFault("Modelo fuera de la serie A compatible con este demo");
        return info;
    }
    public void startScan() throws IOException { request(0x20, 5, 0x81, 1); }
    public String stage() { return stage; }
    private static String hex(byte[] bytes) {
        StringBuilder result=new StringBuilder();
        for(byte b:bytes) { if(result.length()>0) result.append(' '); result.append(String.format(Locale.ROOT,"%02X",b&255)); }
        return result.toString();
    }
}
