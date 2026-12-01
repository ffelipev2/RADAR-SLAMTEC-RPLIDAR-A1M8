package cl.felipe.rplidar;

import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import com.hoho.android.usbserial.driver.Ch34xSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import java.io.IOException;
import java.util.List;

/** A single worker owns USB I/O; permission decisions stay with the Activity. */
public final class UsbLidarSession {
    public interface Listener {
        void status(String state, String message);
        void info(RplidarProtocol.Info info);
        void scan(Scan scan);
    }
    private final UsbManager manager;
    private final Listener listener;
    private volatile boolean running;
    private Thread worker;
    public UsbLidarSession(UsbManager manager, Listener listener) { this.manager = manager; this.listener = listener; }
    public synchronized boolean start(UsbDevice device) {
        if (worker != null && worker.isAlive()) return false;
        running = true;
        worker = new Thread(() -> run(device), "rplidar-usb");
        worker.start(); return true;
    }
    public void stop() { running = false; if (worker != null) worker.interrupt(); }
    public synchronized boolean isAlive() { return worker != null && worker.isAlive(); }

    private UsbDevice find(UsbDevice original) throws IOException {
        UsbDevice single = null; int count = 0;
        for (UsbDevice device : manager.getDeviceList().values()) {
            if (device.getVendorId() == original.getVendorId() && device.getProductId() == original.getProductId()) {
                if (device.getDeviceName().equals(original.getDeviceName())) return device;
                single = device; count++;
            }
        }
        if (count == 1) return single;
        if (count > 1) throw new RplidarProtocol.SensorFault("Hay varios adaptadores. Desconecta y selecciona el correcto.");
        throw new IOException("El adaptador USB no está conectado");
    }
    private void run(UsbDevice original) {
        String identity = null; int failures = 0, retries = 0;
        try {
            while (running) {
                UsbSerialPort port = null; UsbDeviceConnection connection = null;
                BufferedUsbTransport transport = null;
                RplidarProtocol protocol = null;
                String phase="buscar adaptador";
                boolean normalClose = false; int delay = 0;
                try {
                    UsbDevice device = find(original);
                    if (!manager.hasPermission(device)) {
                        listener.status("permission", "Pulsa Conectar USB para autorizar el adaptador.");
                        break;
                    }
                    phase="abrir USB";
                    listener.status("connecting", "Abriendo el adaptador CH340…");
                    connection = manager.openDevice(device);
                    if (connection == null) throw new IOException("Android no pudo abrir el USB. Revisa el permiso y OTG.");
                    port = new Ch34xSerialDriver(device).getPorts().get(0);
                    phase="inicializar controlador CH340";
                    port.open(connection);
                    phase="configurar 115200 / 8N1";
                    port.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
                    port.setFlowControl(UsbSerialPort.FlowControl.NONE);
                    port.setRTS(true);
                    port.setDTR(false);
                    final UsbSerialPort activePort = port;
                    transport = new BufferedUsbTransport(new RplidarProtocol.Transport() {
                        public int read(byte[] buffer, int timeout) throws IOException { return activePort.read(buffer, timeout); }
                        public void write(byte[] buffer, int timeout) throws IOException { activePort.write(buffer, timeout); }
                    },port.getReadEndpoint().getMaxPacketSize());
                    protocol = new RplidarProtocol(transport, () -> running);
                    phase="consultar sensor";
                    listener.status("connecting", "USB abierto. Consultando identificación y salud…");
                    RplidarProtocol.Info info = protocol.begin();
                    if (identity != null && !identity.equals(info.serial))
                        throw new RplidarProtocol.SensorFault("El número de serie cambió. Selecciona de nuevo el sensor.");
                    identity = info.serial; listener.info(info);
                    protocol.startScan();
                    phase="leer escaneo";
                    StandardScanParser parser = new StandardScanParser(System.nanoTime());
                    boolean received = false;
                    byte[] buffer = new byte[4096];
                    while (running) {
                        int count = transport.read(buffer, 200);
                        long now = System.nanoTime();
                        List<Scan> scans = parser.feed(buffer, Math.max(0, count), now);
                        for (Scan scan : scans) {
                            if (!received) listener.status("live", "Escaneo real. Mueve un objeto alrededor del sensor.");
                            received = true; failures = 0; listener.scan(scan);
                        }
                        long nodeLimit = received ? 5_000_000_000L : 12_000_000_000L;
                        if (now-parser.lastNodeNanos > nodeLimit || now-parser.lastTurnNanos > 12_000_000_000L)
                            throw new IOException("USB sin vueltas reconocibles. Revisa el cable y la alimentación.");
                    }
                    normalClose = true;
                } catch (RplidarProtocol.SensorFault fault) {
                    listener.status("error", fault.getMessage()); break;
                } catch (Exception error) {
                    if (!running) { normalClose = true; break; }
                    failures++; retries++;
                    delay = Math.min(8, 1 << Math.min(3, failures-1));
                    String detail="Etapa: "+phase+(protocol==null?"":" / "+protocol.stage())+"\n"+
                        error.getClass().getSimpleName()+": "+(error.getMessage()==null?"USB interrumpido":error.getMessage())+
                        (transport==null?"":"\n"+transport.diagnostics());
                    listener.status("retry", "Reconectando · intento "+retries+" · "+delay+" s\n"+detail);
                } finally {
                    if (port != null) {
                        if (normalClose) {
                            try { port.write(new byte[]{(byte) 0xA5, 0x25}, 300); port.setDTR(true); }
                            catch (Exception ignored) { /* Closing still releases a detached device. */ }
                        }
                        try { port.close(); } catch (IOException ignored) {}
                    } else if (connection != null) connection.close();
                }
                if (delay > 0 && running) {
                    try { Thread.sleep(delay*1000L); }
                    catch (InterruptedException ignored) { Thread.currentThread().interrupt(); break; }
                }
            }
        } finally { running = false; listener.status("closed", "Puerto USB liberado"); }
    }
}
