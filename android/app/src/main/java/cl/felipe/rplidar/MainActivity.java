package cl.felipe.rplidar;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/** Foreground-only USB demo: no network, location, or storage permissions. */
public final class MainActivity extends Activity {
    private static final String USB_PERMISSION="cl.felipe.rplidar.USB_PERMISSION";
    private static final int SAVE_CAPTURE=70;
    private static final double[] RADII={250,500,750,1000,2000,3000,6000,12000};
    private static final double[] THRESHOLDS={250,500,1000,1500};
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AtomicReference<Scan> latest=new AtomicReference<>();
    private final List<UsbDevice> devices=new ArrayList<>();
    private UsbManager usb;
    private UsbLidarSession session;
    private volatile long generation;
    private boolean active, synthetic, paused, sessionBusy, waitingPermission, saving, destroyed;
    private int radiusIndex=6, rotationIndex, thresholdIndex=1;
    private Scan shown;
    private RplidarProtocol.Info sensorInfo;
    private String state="idle", message="Conecta el CH340 mediante un adaptador USB OTG.", badge="LISTO PARA CONECTAR";
    private TextView status, note, sensor, distance, pointCount, hz;
    private TextView lastErrorView;
    private String lastUsbError="";
    private final List<String> usbHistory=new ArrayList<>();
    private Button connect, disconnect, simulate, pause, capture;
    private Spinner deviceSpinner, radiusSpinner;
    private RadarView radar;
    private PendingCapture pendingCapture;
    private String requestedDevice;

    private final BroadcastReceiver permissionReceiver=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            if(!USB_PERMISSION.equals(intent.getAction()) || !waitingPermission) return;
            UsbDevice device=intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            waitingPermission=false;
            if(device!=null && device.getDeviceName().equals(requestedDevice) && usb.hasPermission(device) && containsDevice(device)) startUsb(device);
            else { state="idle"; badge="PERMISO USB DENEGADO"; message="Puedes volver a solicitarlo con Conectar USB."; }
            requestedDevice=null;
            updateControls();
        }
    };
    private final BroadcastReceiver attachReceiver=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            if(!sessionBusy) refreshDevices();
        }
    };
    private final Runnable ticker=new Runnable() {
        @Override public void run() {
            if(destroyed) return;
            render(); main.postDelayed(this,67);
        }
    };
    @Override public void onCreate(Bundle stateBundle) {
        super.onCreate(stateBundle);
        usb=(UsbManager)getSystemService(USB_SERVICE);
        IntentFilter permissionFilter=new IntentFilter(USB_PERMISSION);
        IntentFilter devicesFilter=new IntentFilter();
        devicesFilter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        devicesFilter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        ContextCompat.registerReceiver(this,permissionReceiver,permissionFilter,ContextCompat.RECEIVER_NOT_EXPORTED);
        ContextCompat.registerReceiver(this,attachReceiver,devicesFilter,ContextCompat.RECEIVER_EXPORTED);
        buildUi(); refreshDevices(); main.post(ticker);
    }
    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration); buildUi(); refreshDevices(); render();
    }
    @Override protected void onStop() {
        super.onStop();
        if(!isChangingConfigurations() && (sessionBusy || synthetic || waitingPermission)) {
            stopReading();
            message="Lectura detenida al salir de la app. Pulsa Conectar USB para reanudar.";
        }
    }
    @Override protected void onDestroy() {
        destroyed=true; main.removeCallbacksAndMessages(null); generation++;
        if(session!=null) session.stop();
        unregisterReceiver(permissionReceiver); unregisterReceiver(attachReceiver);
        super.onDestroy();
    }

    private int dp(float value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private TextView text(String value,int size,int color) {
        TextView view=new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setFontFeatureSettings("tnum"); return view;
    }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private Button button(String label,int id,Runnable action) {
        Button button=new Button(this); button.setText(label); button.setId(id); button.setAllCaps(false);
        button.setTextSize(13); button.setTextColor(RadarView.TEXT);
        button.setMinHeight(dp(48)); button.setMinimumHeight(dp(48));
        button.setBackgroundTintList(ColorStateList.valueOf(RadarView.PANEL));
        button.setOnClickListener(v->action.run()); return button;
    }
    private void pair(LinearLayout parent,Button a,Button b) {
        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,dp(52),1); left.setMarginEnd(dp(4));
        row.addView(a,left); row.addView(b,new LinearLayout.LayoutParams(0,dp(52),1));
        parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private void buildUi() {
        LinearLayout root=column(); root.setBackgroundColor(RadarView.BG); root.setPadding(dp(16),dp(8),dp(16),dp(8));
        root.setOnApplyWindowInsetsListener((view,insets)-> {
            view.setPadding(dp(16)+insets.getSystemWindowInsetLeft(),dp(8)+insets.getSystemWindowInsetTop(),
                dp(16)+insets.getSystemWindowInsetRight(),dp(8)+insets.getSystemWindowInsetBottom()); return insets;
        });
        LinearLayout heading=new LinearLayout(this); heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text("LIDAR / 360°",23,RadarView.TEXT); title.setTypeface(null,Typeface.BOLD);
        heading.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));
        status=text(badge,10,RadarView.GREEN); status.setId(R.id.status); status.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        heading.addView(status,new LinearLayout.LayoutParams(-2,dp(44))); root.addView(heading);
        sensor=text("USB OTG · CH340 · 115200 baudios",11,RadarView.MUTED); sensor.setPadding(0,0,0,dp(9)); root.addView(sensor);
        radar=new RadarView(this);
        LinearLayout controls=column(); controls.setPadding(dp(12),dp(10),dp(12),dp(12)); controls.setBackgroundColor(RadarView.PANEL);
        LinearLayout stats=new LinearLayout(this); stats.setOrientation(LinearLayout.HORIZONTAL);
        distance=metric(stats,"MÁS CERCANO",R.id.distance);
        pointCount=metric(stats,"PUNTOS / VUELTA",R.id.points);
        hz=metric(stats,"VUELTAS / S",0);
        controls.addView(stats); gap(controls,12);
        controls.addView(text("ADAPTADOR USB",10,RadarView.MUTED));
        deviceSpinner=new Spinner(this); controls.addView(deviceSpinner,new LinearLayout.LayoutParams(-1,dp(48)));
        connect=button("Conectar USB",R.id.connect,this::connectUsb);
        disconnect=button("Desconectar",R.id.disconnect,this::stopReading);
        pair(controls,connect,disconnect);
        simulate=button("Simulación",R.id.simulate,this::startSimulation);
        pause=button("Pausar vista",R.id.pause,()-> { if(shown!=null) { paused=!paused; updateControls(); } });
        pair(controls,simulate,pause);
        Button close=button("Detalle cercano",R.id.close_detail,()-> { radiusIndex=1; radiusSpinner.setSelection(1); });
        capture=button("Guardar captura",R.id.capture,this::capture);
        pair(controls,close,capture);
        Button diagnostics=button("Copiar diagnóstico USB",R.id.diagnostics,this::copyDiagnostics);
        controls.addView(diagnostics,new LinearLayout.LayoutParams(-1,dp(48)));
        gap(controls,10);
        radiusSpinner=choice(controls,"Radio visible",new String[]{"25 cm","50 cm","75 cm","1 m","2 m","3 m","6 m · general","12 m"},radiusIndex,
            selection->radiusIndex=selection); radiusSpinner.setId(R.id.radius);
        choice(controls,"Giro de la vista",new String[]{"0°","90°","180°","270°"},rotationIndex,selection->rotationIndex=selection);
        choice(controls,"Umbral de proximidad",new String[]{"25 cm","50 cm","1 m","1,5 m"},thresholdIndex,selection->thresholdIndex=selection);
        note=text(message,12,RadarView.MUTED); note.setPadding(0,dp(10),0,dp(8)); controls.addView(note);
        lastErrorView=text("",11,RadarView.AMBER); lastErrorView.setTextIsSelectable(true); controls.addView(lastErrorView);
        controls.addView(text("Verde: retorno · rojo: proximidad\nEl zoom conserva las mediciones originales.",10,RadarView.MUTED));
        boolean wide=getResources().getConfiguration().screenWidthDp>=720 ||
            getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        if(wide) {
            LinearLayout body=new LinearLayout(this);
            body.addView(radar,new LinearLayout.LayoutParams(0,-1,1));
            ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.addView(controls);
            LinearLayout.LayoutParams side=new LinearLayout.LayoutParams(dp(330),-1); side.setMarginStart(dp(12)); body.addView(scroll,side);
            root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        } else {
            ScrollView scroll=new ScrollView(this); LinearLayout body=column();
            int size=Math.min(440,Math.max(270,getResources().getConfiguration().screenWidthDp-32));
            body.addView(radar,new LinearLayout.LayoutParams(-1,dp(size)));
            body.addView(controls,new LinearLayout.LayoutParams(-1,-2)); scroll.addView(body);
            root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        }
        setContentView(root); root.requestApplyInsets(); updateControls();
    }
    private void gap(LinearLayout parent,int size) { View gap=new View(this); parent.addView(gap,new LinearLayout.LayoutParams(1,dp(size))); }
    private TextView metric(LinearLayout parent,String label,int id) {
        LinearLayout metric=column(); metric.addView(text(label,8,RadarView.MUTED)); TextView value=text("—",21,RadarView.TEXT);
        if(id!=0) value.setId(id); metric.addView(value); parent.addView(metric,new LinearLayout.LayoutParams(0,-2,1)); return value;
    }
    private interface Choice { void select(int index); }
    private Spinner choice(LinearLayout parent,String label,String[] values,int selected,Choice choice) {
        parent.addView(text(label,11,RadarView.MUTED)); Spinner spinner=new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values));
        spinner.setSelection(selected); spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p,View v,int position,long id) { choice.select(position); }
            public void onNothingSelected(AdapterView<?> p) {}
        }); parent.addView(spinner,new LinearLayout.LayoutParams(-1,dp(48))); return spinner;
    }
    private boolean containsDevice(UsbDevice candidate) {
        for(UsbDevice device:devices) if(device.getDeviceName().equals(candidate.getDeviceName())) return true;
        return false;
    }
    private void refreshDevices() {
        if(deviceSpinner==null) return;
        String selected=null;
        int position=deviceSpinner.getSelectedItemPosition();
        if(position>=0 && position<devices.size()) selected=devices.get(position).getDeviceName();
        devices.clear();
        for(UsbDevice device:usb.getDeviceList().values())
            if(device.getVendorId()==0x1a86 && (device.getProductId()==0x7523 || device.getProductId()==0x5523)) devices.add(device);
        devices.sort(Comparator.comparing(UsbDevice::getDeviceName));
        List<String> labels=new ArrayList<>(); int newSelection=0;
        for(int i=0;i<devices.size();i++) {
            UsbDevice device=devices.get(i);
            labels.add(String.format(Locale.ROOT,"CH340/341 · %04X:%04X · #%d",device.getVendorId(),device.getProductId(),device.getDeviceId()));
            if(device.getDeviceName().equals(selected)) newSelection=i;
        }
        if(labels.isEmpty()) labels.add("Conecta el CH340 por USB OTG");
        deviceSpinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));
        deviceSpinner.setSelection(newSelection); updateControls();
    }
    private void connectUsb() {
        if(sessionBusy || waitingPermission) return;
        if(synthetic) { synthetic=false; active=false; clearData(); }
        refreshDevices();
        if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            message="Este equipo no informa soporte USB host. Puedes usar Simulación."; render(); return;
        }
        if(devices.isEmpty()) { message="No se detecta CH340. Revisa OTG, el cable y la alimentación del LiDAR."; render(); return; }
        UsbDevice device=devices.get(Math.max(0,deviceSpinner.getSelectedItemPosition()));
        if(!usb.hasPermission(device)) {
            requestedDevice=device.getDeviceName();
            waitingPermission=true; badge="AUTORIZA EL USB"; message="Acepta el permiso de Android para acceder al adaptador.";
            PendingIntent pending=PendingIntent.getBroadcast(this,0,new Intent(USB_PERMISSION).setPackage(getPackageName()),
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            usb.requestPermission(device,pending); updateControls();
        } else startUsb(device);
    }
    private void clearData() { latest.set(null); shown=null; paused=false; sensorInfo=null; }
    private void startUsb(UsbDevice device) {
        if(sessionBusy) return;
        clearData(); synthetic=false; active=true; sessionBusy=true; waitingPermission=false; state="connecting";
        badge="CONECTANDO USB"; final long token=++generation;
        session=new UsbLidarSession(usb,new UsbLidarSession.Listener() {
            public void status(String next,String detail) {
                main.post(()-> {
                    if(destroyed || generation!=token) return;
                    if(!"closed".equals(next)) {
                        usbHistory.add(OffsetDateTime.now()+" ["+next+"] "+detail);
                        if(usbHistory.size()>20) usbHistory.remove(0);
                    }
                    if("closed".equals(next)) {
                        sessionBusy=false; active=false;
                        if(!"error".equals(state) && !"permission".equals(state)) { state="idle"; badge="DESCONECTADO"; }
                        clearData(); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        refreshDevices(); updateControls(); return;
                    }
                    state=next; message=detail;
                    switch(next) {
                        case "connecting": badge="CONECTANDO USB"; break;
                        case "live": badge="EN VIVO · SENSOR REAL"; break;
                        case "retry": badge="RECONECTANDO USB"; lastUsbError=detail; latest.set(null); shown=null; break;
                        case "permission": badge="AUTORIZACIÓN NECESARIA"; latest.set(null); shown=null; break;
                        case "error": badge="ERROR DEL SENSOR"; lastUsbError=detail; latest.set(null); shown=null; break;
                        default: break;
                    }
                    render();
                });
            }
            public void info(RplidarProtocol.Info info) { main.post(()-> { if(generation==token) sensorInfo=info; }); }
            public void scan(Scan scan) { if(generation==token) latest.set(scan); }
        });
        session.start(device); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); updateControls();
    }
    private void stopReading() {
        waitingPermission=false; requestedDevice=null; synthetic=false; active=false; latest.set(null); shown=null; paused=false;
        if(sessionBusy && session!=null) { session.stop(); state="stopping"; badge="DETENIENDO SENSOR"; }
        else { state="idle"; badge="DESCONECTADO"; }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); updateControls();
    }
    private void startSimulation() {
        if(sessionBusy || waitingPermission) return;
        clearData(); active=true; synthetic=true; state="simulation"; badge="SIMULACIÓN · DATOS SINTÉTICOS";
        message="Habitación y objeto móvil generados. No se está leyendo el USB.";
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); updateControls(); render();
    }
    private void updateControls() {
        if(connect==null) return;
        connect.setEnabled(!sessionBusy && !waitingPermission && !saving);
        simulate.setEnabled(!sessionBusy && !waitingPermission && !saving);
        disconnect.setEnabled(active || sessionBusy || waitingPermission);
        deviceSpinner.setEnabled(!sessionBusy && !waitingPermission);
        pause.setEnabled(shown!=null); pause.setText(paused?"Reanudar vista":"Pausar vista");
        capture.setEnabled(shown!=null && !shown.points.isEmpty() && !saving);
    }
    private void render() {
        if(radar==null) return;
        long now=System.nanoTime();
        if(synthetic && active) latest.set(Simulation.scan(now));
        Scan incoming=latest.get(); boolean fresh=active && incoming!=null && now-incoming.receivedNanos<2_000_000_000L;
        if(!fresh) shown=null; else if(!paused || shown==null) shown=incoming;
        status.setText(badge); status.setTextColor(synthetic || "retry".equals(state)?RadarView.AMBER:fresh?RadarView.GREEN:RadarView.MUTED);
        String caption=synthetic?"SIMULACIÓN · DATOS SINTÉTICOS":fresh?"ESCANEO REAL":sessionBusy?"ESPERANDO DATOS DEL SENSOR":"CONECTA EL LIDAR PARA COMENZAR";
        if("retry".equals(state)) caption="ENLACE INTERRUMPIDO / RECONECTANDO";
        if(active && !synthetic && "live".equals(state) && !fresh) status.setText("SIN DATOS · ESPERANDO USB");
        if(shown==null) { distance.setText("—"); pointCount.setText("—"); hz.setText("—"); }
        else {
            double nearest=shown.nearest();
            distance.setText(Double.isInfinite(nearest)?"—":nearest<1000?String.format(Locale.getDefault(),"%.0f mm",nearest):String.format(Locale.getDefault(),"%.2f m",nearest/1000));
            distance.setTextColor(nearest<THRESHOLDS[thresholdIndex]?RadarView.RED:RadarView.TEXT);
            pointCount.setText(Integer.toString(shown.points.size())); hz.setText(String.format(Locale.getDefault(),"%.1f Hz",shown.hz));
        }
        if(sensorInfo!=null) sensor.setText("RPLIDAR "+sensorInfo.modelName()+" · FW "+sensorInfo.firmware+" · HW "+sensorInfo.hardware+" · salud "+(sensorInfo.health==0?"OK":"advertencia"));
        else sensor.setText(synthetic?"Entorno generado · sin lectura USB":"USB OTG · CH340 · 115200 baudios · v"+BuildConfig.VERSION_NAME);
        note.setText(message);
        lastErrorView.setText(lastUsbError.isEmpty()?"":"Último fallo USB:\n"+lastUsbError);
        radar.frame(shown,RADII[radiusIndex],rotationIndex*90,THRESHOLDS[thresholdIndex],caption,synthetic,paused);
        updateControls();
    }
    private void copyDiagnostics() {
        StringBuilder report=new StringBuilder("RPLIDAR Radar Android "+BuildConfig.VERSION_NAME+"\n");
        report.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(" · Android ").append(Build.VERSION.RELEASE)
            .append(" / API ").append(Build.VERSION.SDK_INT).append("\nEstado: ").append(state).append('\n');
        for(UsbDevice device:devices) report.append(String.format(Locale.ROOT,"USB %04X:%04X · permiso=%s\n",
            device.getVendorId(),device.getProductId(),usb.hasPermission(device)));
        if(devices.isEmpty()) report.append("No se detectan adaptadores CH340/341\n");
        if(sensorInfo!=null) report.append("Sensor: ").append(sensorInfo.modelName()).append(" · FW ").append(sensorInfo.firmware).append('\n');
        for(String entry:usbHistory) report.append(entry).append('\n');
        if(!lastUsbError.isEmpty()) report.append("Último fallo:\n").append(lastUsbError).append('\n');
        ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Diagnóstico RPLIDAR",report.toString()));
        Toast.makeText(this,"Diagnóstico copiado. Puedes pegarlo en el chat.",Toast.LENGTH_LONG).show();
    }
    private static final class PendingCapture {
        final String name,csv,json;
        final byte[] png;
        PendingCapture(String name,String csv,String json,byte[] png) { this.name=name; this.csv=csv; this.json=json; this.png=png; }
    }
    private void capture() {
        if(shown==null || shown.points.isEmpty() || saving) return;
        try {
            String prefix=(synthetic?"SIMULACION_":"LIDAR_")+DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS").format(OffsetDateTime.now());
            JSONObject metadata=new JSONObject();
            metadata.put("timestamp",OffsetDateTime.now().toString()); metadata.put("source",synthetic?"simulation":"live");
            metadata.put("paused",paused); metadata.put("view_radius_m",RADII[radiusIndex]/1000); metadata.put("rotation_deg",rotationIndex*90);
            metadata.put("threshold_m",THRESHOLDS[thresholdIndex]/1000); metadata.put("points",shown.points.size()); metadata.put("hz",shown.hz);
            metadata.put("scan_age_seconds",(System.nanoTime()-shown.receivedNanos)/1e9);
            JSONObject info=new JSONObject();
            if(sensorInfo!=null) {
                info.put("model",sensorInfo.modelName()); info.put("model_hex",String.format(Locale.ROOT,"0x%02X",sensorInfo.model));
                info.put("firmware",sensorInfo.firmware); info.put("hardware",sensorInfo.hardware); info.put("serial",sensorInfo.serial);
                info.put("health",sensorInfo.health==0?"OK":"Advertencia"); info.put("health_code",sensorInfo.healthCode);
            }
            metadata.put("sensor",info);
            Bitmap bitmap=radar.capture(); ByteArrayOutputStream png=new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG,100,png); bitmap.recycle();
            pendingCapture=new PendingCapture(prefix,ScanCsv.encode(shown,rotationIndex*90),metadata.toString(2),png.toByteArray());
            Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_TITLE,prefix+".zip");
            saving=true; updateControls(); startActivityForResult(save,SAVE_CAPTURE);
        } catch(Exception error) { saving=false; pendingCapture=null; message="No se pudo preparar la captura: "+error.getMessage(); updateControls(); }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=SAVE_CAPTURE) return;
        PendingCapture pending=pendingCapture; pendingCapture=null;
        if(result!=RESULT_OK || data==null || data.getData()==null || pending==null) { saving=false; updateControls(); return; }
        Uri uri=data.getData();
        new Thread(()-> {
            String outcome;
            try(OutputStream stream=getContentResolver().openOutputStream(uri,"w")) {
                if(stream==null) throw new IOException("Destino de archivo no disponible");
                CaptureArchive.write(stream,pending.name,pending.csv,pending.png,pending.json);
                outcome="Captura guardada: "+pending.name+".zip · CSV + PNG + JSON";
            } catch(Exception error) { outcome="No se pudo guardar: "+error.getMessage(); }
            final String note=outcome;
            main.post(()-> { if(!destroyed) { saving=false; message=note; Toast.makeText(this,note,Toast.LENGTH_LONG).show(); updateControls(); } });
        },"rplidar-export").start();
    }
}
