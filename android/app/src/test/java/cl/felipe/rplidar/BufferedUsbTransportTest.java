package cl.felipe.rplidar;

import org.junit.Test;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class BufferedUsbTransportTest {
    /** Models an endpoint that cannot receive a USB packet into a tiny buffer. */
    private static final class PacketEndpoint implements RplidarProtocol.Transport {
        final ArrayDeque<byte[]> packets=new ArrayDeque<>();
        int reads;
        public int read(byte[] buffer,int timeout) throws IOException {
            if(buffer.length<64) throw new IOException("USB request smaller than endpoint packet");
            reads++;
            byte[] packet=packets.poll();
            if(packet==null) return 0;
            System.arraycopy(packet,0,buffer,0,packet.length); return packet.length;
        }
        public void write(byte[] command,int timeout) {
            if((command[1]&255)==0x50) {
                byte[] response=new byte[27];
                byte[] head={(byte)0xA5,0x5A,20,0,0,0,4,0x18,29,1,7};
                System.arraycopy(head,0,response,0,head.length); packets.add(response);
            } else if((command[1]&255)==0x52) packets.add(new byte[]{(byte)0xA5,0x5A,3,0,0,0,6,0,0,0});
            else if((command[1]&255)==0x20) packets.add(new byte[]{(byte)0xA5,0x5A,5,0,0,0x40,(byte)0x81,
                81,1,0,(byte)0xA0,15, 81,1,0,(byte)0xA0,15});
        }
    }
    @Test public void shortReadsRetainTheRestOfACompleteUsbPacket() throws Exception {
        PacketEndpoint raw=new PacketEndpoint(); byte[] reply=new byte[27];
        for(int i=0;i<reply.length;i++) reply[i]=(byte)i;
        raw.packets.add(reply); BufferedUsbTransport transport=new BufferedUsbTransport(raw,64);
        byte[] descriptor=new byte[7],payload=new byte[20];
        assertEquals(7,transport.read(descriptor,200)); assertEquals(20,transport.read(payload,200));
        assertArrayEquals(Arrays.copyOfRange(reply,0,7),descriptor);
        assertArrayEquals(Arrays.copyOfRange(reply,7,27),payload); assertEquals(1,raw.reads);
    }
    @Test public void scanBytesPrefetchedWithDescriptorReachTheParser() throws Exception {
        PacketEndpoint raw=new PacketEndpoint(); BufferedUsbTransport transport=new BufferedUsbTransport(raw,64);
        RplidarProtocol protocol=new RplidarProtocol(transport,()->true);
        assertEquals("A1M8",protocol.begin().modelName()); protocol.startScan();
        byte[] scanBytes=new byte[4096]; int count=transport.read(scanBytes,200);
        assertEquals(10,count);
        List<Scan> scans=new StandardScanParser(0).feed(scanBytes,count,1_000_000_000L);
        assertEquals(1,scans.size()); assertEquals(1000,scans.get(0).points.get(0).distance,0);
        assertTrue(transport.diagnostics().contains("RX=54 B"));
    }
    @Test public void timeoutDoesNotReturnAlreadyConsumedBytes() throws Exception {
        PacketEndpoint raw=new PacketEndpoint(); raw.packets.add(new byte[]{1,2,3});
        BufferedUsbTransport transport=new BufferedUsbTransport(raw,64);
        assertEquals(2,transport.read(new byte[2],200)); assertEquals(1,transport.read(new byte[8],200));
        assertEquals(0,transport.read(new byte[8],200)); assertEquals(0,transport.read(new byte[8],200));
    }
    @Test public void unbufferedProtocolReproducesSmallUsbRequestFailure() throws Exception {
        try { new RplidarProtocol(new PacketEndpoint(),()->true).begin(); fail("Expected undersized USB request"); }
        catch(IOException expected) { assertTrue(expected.getMessage().contains("smaller than endpoint")); }
    }
}
