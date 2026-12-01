package cl.felipe.rplidar;

import java.io.IOException;
import java.util.Locale;

/**
 * Converts USB packets into a byte stream. A USB IN request must have room for
 * a complete endpoint packet, even when the protocol only wants one byte.
 * Reading one packet per bulk request also avoids a large continuous transfer
 * timing out before its requested buffer can fill on Android USB host stacks.
 */
public final class BufferedUsbTransport implements RplidarProtocol.Transport {
    private final RplidarProtocol.Transport raw;
    private final byte[] packet;
    private int offset, length;
    private long rxBytes, txBytes;
    private final StringBuilder responsePreview=new StringBuilder();

    public BufferedUsbTransport(RplidarProtocol.Transport raw,int endpointPacketSize) {
        if(endpointPacketSize<=0 || endpointPacketSize>16384)
            throw new IllegalArgumentException("Tamaño de paquete USB inválido");
        this.raw=raw; packet=new byte[endpointPacketSize];
    }
    @Override public int read(byte[] destination,int timeoutMs) throws IOException {
        if(destination.length==0) return 0;
        if(offset==length) {
            int count=raw.read(packet,timeoutMs);
            if(count<=0) return 0;
            if(count>packet.length) throw new IOException("El transporte devolvió un tamaño de paquete inválido");
            offset=0; length=count; rxBytes+=count;
            for(int i=0;i<count && responsePreview.length()<95;i++) {
                if(responsePreview.length()>0) responsePreview.append(' ');
                responsePreview.append(String.format(Locale.ROOT,"%02X",packet[i]&255));
            }
        }
        int count=Math.min(destination.length,length-offset);
        System.arraycopy(packet,offset,destination,0,count); offset+=count;
        return count;
    }
    @Override public void write(byte[] source,int timeoutMs) throws IOException {
        raw.write(source,timeoutMs); txBytes+=source.length; responsePreview.setLength(0);
    }
    public String diagnostics() {
        return "TX="+txBytes+" B · RX="+rxBytes+" B · paquete USB="+packet.length+" B"+
            (responsePreview.length()==0?" · sin respuesta al último comando":"\nÚltima respuesta: "+responsePreview);
    }
}
