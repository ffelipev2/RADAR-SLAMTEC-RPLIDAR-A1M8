package cl.felipe.rplidar;

import org.junit.Test;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipInputStream;
import java.io.ByteArrayInputStream;
import static org.junit.Assert.*;

public class ProtocolTest {
    private static byte[] node(boolean first,int quality,double angle,double distance) {
        int a=((int)(angle*64)<<1)|1,d=(int)(distance*4);
        return new byte[]{(byte)((quality<<2)|(first?1:2)),(byte)a,(byte)(a>>8),(byte)d,(byte)(d>>8)};
    }
    private static byte[] concat(byte[]... arrays) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(byte[] array:arrays) out.write(array,0,array.length);
        return out.toByteArray();
    }
    @Test public void fragmentedReadsPreserveAngleDistanceAndRevolution() {
        StandardScanParser parser=new StandardScanParser(0);
        byte[] stream=concat(node(false,30,10,2000),node(true,15,123.25,1275.5),node(false,20,180,500),node(true,15,1,100));
        List<Scan> output=new ArrayList<>();
        for(byte b:stream) output.addAll(parser.feed(new byte[]{b},1,1_000_000_000L));
        assertEquals(1,output.size()); assertEquals(2,output.get(0).points.size());
        Scan.Point point=output.get(0).points.get(0);
        assertEquals(123.25,point.angle,0); assertEquals(1275.5,point.distance,0); assertEquals(15,point.quality);
        assertEquals(4,parser.nodes);
    }
    @Test public void invalidSyncRecoversWithoutFabricatedPoints() {
        StandardScanParser parser=new StandardScanParser(0);
        byte[] stream=concat(new byte[]{0,0,0},node(true,31,12.5,4321.25),node(true,10,1,1000));
        List<Scan> output=parser.feed(stream,stream.length,1_000_000_000L);
        assertEquals(3,parser.discarded); assertEquals(1,output.size());
        assertEquals(4321.25,output.get(0).points.get(0).distance,0);
    }
    @Test public void emptyRevolutionsRemainValidFrames() {
        StandardScanParser parser=new StandardScanParser(0);
        byte[] stream=concat(node(true,0,0,0),node(true,0,0,0));
        List<Scan> output=parser.feed(stream,stream.length,1_000_000_000L);
        assertEquals(1,output.size()); assertTrue(output.get(0).points.isEmpty());
        assertEquals(2,parser.revolutions); assertTrue(Double.isInfinite(output.get(0).nearest()));
    }
    private static final class FakeTransport implements RplidarProtocol.Transport {
        final ArrayDeque<Byte> input=new ArrayDeque<>(); final boolean badHealth;
        final List<Integer> commands=new ArrayList<>();
        FakeTransport(boolean badHealth) { this.badHealth=badHealth; }
        public int read(byte[] buffer,int timeout) {
            int count=0;
            while(count<Math.min(buffer.length,2) && !input.isEmpty()) buffer[count++]=input.removeFirst();
            return count;
        }
        public void write(byte[] buffer,int timeout) {
            int command=buffer[1]&255; commands.add(command);
            byte[] reply=new byte[0];
            if(command==0x50) {
                byte[] info=new byte[20]; info[0]=0x18; info[1]=29; info[2]=1; info[3]=7;
                reply=concat(new byte[]{(byte)0xA5,0x5A,20,0,0,0,4},info);
            } else if(command==0x52)
                reply=new byte[]{(byte)0xA5,0x5A,3,0,0,0,6,(byte)(badHealth?2:0),0,0};
            else if(command==0x20) reply=new byte[]{(byte)0xA5,0x5A,5,0,0,0x40,(byte)0x81};
            for(byte b:reply) input.add(b);
        }
    }
    @Test public void infoHealthAndScanDescriptorsHandlePartialUsbReads() throws Exception {
        FakeTransport transport=new FakeTransport(false);
        RplidarProtocol protocol=new RplidarProtocol(transport,()->true);
        RplidarProtocol.Info info=protocol.begin(); protocol.startScan();
        assertEquals("A1M8",info.modelName()); assertEquals("1.29",info.firmware); assertEquals(7,info.hardware);
        assertEquals(Arrays.asList(0x25,0x50,0x52,0x20),transport.commands);
    }
    @Test public void healthProtectionDoesNotStartScanning() throws Exception {
        FakeTransport transport=new FakeTransport(true);
        try { new RplidarProtocol(transport,()->true).begin(); fail("Expected health error"); }
        catch(RplidarProtocol.SensorFault expected) { assertFalse(transport.commands.contains(0x20)); }
    }
    @Test public void csvUsesRotatedCoordinatesWithoutChangingMeasurement() {
        Scan scan=new Scan(Arrays.asList(new Scan.Point(0,1000,20)),5,0);
        String csv=ScanCsv.encode(scan,90);
        assertTrue(csv.contains("0.0000,1000.00,20,90.0000,1000.000,0.000"));
        assertEquals(0,scan.points.get(0).angle,0);
    }
    @Test public void captureIsAThreeFileArchive() throws Exception {
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        CaptureArchive.write(output,"SIMULACION_test","CSV",new byte[]{1,2,3},"{}");
        ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(output.toByteArray()));
        assertEquals("SIMULACION_test.csv",zip.getNextEntry().getName());
        assertEquals("SIMULACION_test.png",zip.getNextEntry().getName());
        assertEquals("SIMULACION_test.json",zip.getNextEntry().getName());
        assertNull(zip.getNextEntry()); zip.close();
    }
    @Test public void simulationProducesFinitePositiveDistances() {
        Scan scan=Simulation.scan(1_000_000_000L);
        assertEquals(360,scan.points.size());
        for(Scan.Point point:scan.points) assertTrue(Double.isFinite(point.distance)&&point.distance>0);
    }
}
