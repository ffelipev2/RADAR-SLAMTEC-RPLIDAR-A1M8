package cl.felipe.rplidar;

import android.os.Looper;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;
import org.junit.Test;
import org.junit.Before;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.annotation.GraphicsMode;
import java.time.Duration;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w1000dp-h650dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MainActivityTest {
    @Test public void diagnosticsCanBeCopiedWithoutAUsbDevice() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get(); activity.findViewById(R.id.diagnostics).performClick();
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            String report=clipboard.getPrimaryClip().getItemAt(0).getText().toString();
            assertTrue(report.contains("RPLIDAR Radar Android 1.0.1"));
            assertTrue(report.contains("No se detectan adaptadores"));
        }
    }
    @Before public void grantManifestSignaturePermission() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("cl.felipe.rplidar.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
    }
    @Test public void renderTabletPreview() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get(); activity.findViewById(R.id.simulate).performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
            android.view.View view=activity.getWindow().getDecorView();
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(1000,android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(650,android.view.View.MeasureSpec.EXACTLY));
            view.layout(0,0,1000,650);
            android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(1000,650,android.graphics.Bitmap.Config.ARGB_8888);
            view.draw(new android.graphics.Canvas(bitmap));
            java.io.File directory=new java.io.File(System.getProperty("radar.preview.dir")); directory.mkdirs();
            java.io.File image=new java.io.File(directory,"radar-tablet-preview.png");
            try(java.io.FileOutputStream output=new java.io.FileOutputStream(image)) {
                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output));
            }
            assertTrue(image.length()>1000); bitmap.recycle();
        }
    }
    @Test public void simulationPauseAndNearZoomWorkWithoutUsb() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            activity.findViewById(R.id.simulate).performClick(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
            assertEquals("360",((TextView)activity.findViewById(R.id.points)).getText().toString());
            assertTrue(((TextView)activity.findViewById(R.id.status)).getText().toString().contains("SIMULACIÓN"));
            activity.findViewById(R.id.pause).performClick();
            assertEquals("Reanudar vista",((Button)activity.findViewById(R.id.pause)).getText().toString());
            activity.findViewById(R.id.close_detail).performClick();
            assertEquals(1,((Spinner)activity.findViewById(R.id.radius)).getSelectedItemPosition());
            activity.findViewById(R.id.disconnect).performClick(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
            assertEquals("—",((TextView)activity.findViewById(R.id.points)).getText().toString());
            assertFalse(activity.findViewById(R.id.disconnect).isEnabled());
        }
    }
    @Test public void movingAppToBackgroundStopsAcquisition() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get(); activity.findViewById(R.id.simulate).performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
            controller.pause().stop(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
            assertFalse(activity.findViewById(R.id.disconnect).isEnabled());
            assertEquals("—",((TextView)activity.findViewById(R.id.points)).getText().toString());
        }
    }
    @Test public void capturePickerHasAnExplicitZipDestination() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get(); activity.findViewById(R.id.simulate).performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
            activity.findViewById(R.id.capture).performClick();
            android.content.Intent intent=shadowOf(activity).getNextStartedActivityForResult().intent;
            assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT,intent.getAction());
            assertEquals("application/zip",intent.getType());
            assertTrue(intent.getStringExtra(android.content.Intent.EXTRA_TITLE).startsWith("SIMULACION_"));
        }
    }
}
