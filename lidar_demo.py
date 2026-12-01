"""Demo local de LiDAR. Sin servidor y sin conexión a Internet."""
import argparse
import csv
import json
import logging
import math
from pathlib import Path
import queue
import threading
import time
from datetime import datetime
import tkinter as tk
from tkinter import ttk, messagebox
from PIL import Image, ImageDraw, ImageFont, ImageTk
from serial.tools import list_ports
from lidar_driver import RPLidar
from lidar_session import run_session

BASE = Path(__file__).resolve().parent
BG, PANEL, TEXT, MUTED, GREEN, ORANGE, RED = '#080F19', '#101D2B', '#E3EDF5', '#8399AE', '#45E2B0', '#FFC56B', '#FF6D7E'


def export_scan(path, points, rotation=0):
    with open(path, 'w', newline='', encoding='utf-8-sig') as f:
        writer = csv.writer(f)
        writer.writerow(['angle_sensor_deg', 'distance_mm', 'quality', 'angle_view_deg', 'x_right_mm', 'y_forward_mm'])
        for angle, distance, quality in points:
            view = (angle+rotation) % 360
            rad = math.radians(view)
            writer.writerow([angle, distance, quality, view, round(distance*math.sin(rad), 3), round(distance*math.cos(rad), 3)])


def simulated_scan(t):
    points = []
    # Rectangular room and a moving circular target; synthetic data only.
    cx, cy = 1300*math.sin(t*.6), 1400
    for angle in range(360):
        a = math.radians(angle)
        dx, dy = math.sin(a), math.cos(a)
        walls = [2600/abs(dx) if abs(dx) > .001 else 1e9, 2200/abs(dy) if abs(dy) > .001 else 1e9]
        d = min(walls)
        projection = cx*dx+cy*dy
        discriminant = projection**2-(cx*cx+cy*cy-240**2)
        if discriminant > 0 and projection > 0:
            d = min(d, projection-math.sqrt(discriminant))
        points.append((float(angle), d+5*math.sin(angle*7+t), 30))
    return points


class Demo:
    def __init__(self, root, port, autoconnect=False):
        self.root = root
        root.title('LIDAR / Vista 360')
        root.geometry('1180x800')
        root.minsize(960, 800)
        root.configure(bg=BG)
        self.events = queue.Queue(maxsize=8)
        self.stop = threading.Event()
        self.worker = None
        self.mode = 'idle'
        self.points = []
        self.shown_points = []
        self.info = {}
        self.last_scan = 0
        self.shown_at = 0
        self.shown_hz = 0
        self.paused = False
        self.image = None
        self.hz = 0
        self.closed = False
        self.port = tk.StringVar(value=port)
        self.scale = tk.StringVar(value='6')
        self.rotation = tk.StringVar(value='0')
        self.near = tk.StringVar(value='0.50')
        self.status = tk.StringVar(value='LISTO PARA CONECTAR')
        self.detail = tk.StringVar(value='COM17 · 115200 baudios · escaneo estándar')
        self.note = tk.StringVar(value='Coloca el sensor horizontal sobre una superficie estable.')
        self.metrics = {}
        self._build()
        root.protocol('WM_DELETE_WINDOW', self.close)
        root.bind('<space>', lambda e: self.toggle_pause() if not isinstance(e.widget, ttk.Combobox) else None)
        self.tick()
        if autoconnect:
            root.after(300, self.connect)

    def label(self, parent, text='', size=10, color=TEXT, **kw):
        return tk.Label(parent, text=text, font=('Segoe UI', size), bg=parent['bg'], fg=color, **kw)

    def _build(self):
        style = ttk.Style()
        style.theme_use('clam')
        style.configure('TButton', background='#20384B', foreground=TEXT, borderwidth=0, padding=(12, 9), font=('Segoe UI', 10))
        style.map('TButton', background=[('active', '#315369'), ('disabled', '#142332')], foreground=[('disabled', MUTED)])
        style.configure('Accent.TButton', background='#137E68', foreground='white')
        style.map('Accent.TButton', background=[('active', '#17967B')])
        style.configure('TCombobox', fieldbackground='#1A2B3E', background='#20384B', foreground=TEXT, padding=6, arrowsize=14)
        style.map('TCombobox', fieldbackground=[('readonly', '#1A2B3E')], foreground=[('readonly', TEXT)])
        top = tk.Frame(self.root, bg=BG)
        top.pack(fill='x', padx=24, pady=(19, 12))
        self.label(top, 'LIDAR', 24).pack(side='left')
        self.label(top, ' /  VISTA 360', 13, MUTED).pack(side='left', padx=(4, 25))
        self.badge = self.label(top, size=10, color=GREEN, textvariable=self.status)
        self.badge.pack(side='right')
        bar = tk.Frame(self.root, bg=PANEL, padx=14, pady=11)
        bar.pack(fill='x', padx=24)
        self.label(bar, 'PUERTO', 9, MUTED).pack(side='left', padx=(0, 8))
        self.ports = ttk.Combobox(bar, textvariable=self.port, values=[p.device for p in list_ports.comports()], width=8)
        self.ports.pack(side='left')
        self.connect_button = ttk.Button(bar, text='Conectar LiDAR', style='Accent.TButton', command=self.connect)
        self.connect_button.pack(side='left', padx=8)
        self.disconnect_button = ttk.Button(bar, text='Desconectar', command=self.disconnect, state='disabled')
        self.disconnect_button.pack(side='left')
        self.sim_button = ttk.Button(bar, text='Simulación', command=self.simulate)
        self.sim_button.pack(side='left', padx=8)
        self.pause_button = ttk.Button(bar, text='Pausar vista', command=self.toggle_pause)
        self.pause_button.pack(side='right')
        ttk.Button(bar, text='Detalle cercano', command=self.close_detail).pack(side='right', padx=8)
        body = tk.Frame(self.root, bg=BG)
        body.pack(fill='both', expand=True, padx=24, pady=14)
        self.radar = tk.Label(body, bg=BG, bd=0)
        self.radar.pack(side='left', fill='both', expand=True)
        aside = tk.Frame(body, bg=PANEL, width=265, padx=20, pady=12)
        aside.pack(side='right', fill='y', padx=(18, 0))
        aside.pack_propagate(False)
        self.label(aside, 'LECTURA DEL ENTORNO', 10, MUTED).pack(anchor='w')
        for key, title in [('distance', 'OBJETO MÁS CERCANO'), ('points', 'PUNTOS / VUELTA'), ('hz', 'VUELTAS / SEGUNDO')]:
            self.label(aside, title, 9, MUTED).pack(anchor='w', pady=(10, 0))
            var = tk.StringVar(value='—')
            self.metrics[key] = var
            self.label(aside, size=23 if key == 'distance' else 18, textvariable=var).pack(anchor='w')
        self.proximity = self.label(aside, 'SIN DATOS', 10, MUTED)
        self.proximity.pack(anchor='w', pady=(6, 8))
        for title, var, values in [('Radio visible · metros', self.scale, ['0.25', '0.5', '0.75', '1', '2', '3', '6', '12']), ('Giro de la vista · grados', self.rotation, ['0', '90', '180', '270']), ('Umbral de proximidad · metros', self.near, ['0.25', '0.50', '1.00', '1.50'])]:
            self.label(aside, title, 10, MUTED).pack(anchor='w', pady=(6, 3))
            ttk.Combobox(aside, textvariable=var, values=values, state='readonly', width=20).pack(fill='x')
        ttk.Button(aside, text='Guardar CSV + imagen', command=self.capture).pack(fill='x', pady=(12, 6))
        self.label(aside, 'Verde: distancia · rojo: proximidad', 8, MUTED).pack(anchor='w', pady=4)
        footer = tk.Frame(self.root, bg=BG)
        footer.pack(fill='x', padx=24, pady=(0, 15))
        self.label(footer, size=9, color=MUTED, textvariable=self.detail).pack(anchor='w')
        self.label(footer, size=9, color=MUTED, textvariable=self.note, wraplength=1050, justify='left').pack(anchor='w', pady=(4, 0))

    def emit(self, kind, value):
        # Bounded queue: retain freshest scans, never grow with a slow renderer.
        try:
            self.events.put_nowait((kind, value))
        except queue.Full:
            if kind == 'scan':
                return
            try:
                self.events.get_nowait()
            except queue.Empty:
                pass
            self.events.put_nowait((kind, value))

    def live_worker(self, port):
        run_session(port, self.stop, self.emit)

    def set_controls(self, active):
        self.connect_button.configure(state='disabled' if active else 'normal')
        self.sim_button.configure(state='disabled' if active else 'normal')
        self.disconnect_button.configure(state='normal' if active else 'disabled')
        self.ports.configure(state='disabled' if active else 'normal')

    def reset_data(self):
        self.points, self.shown_points, self.info = [], [], {}
        self.last_scan, self.hz, self.paused = 0, 0, False
        self.pause_button.configure(text='Pausar vista')

    def connect(self):
        if self.worker and self.worker.is_alive():
            return
        if not self.port.get().strip():
            return
        self.reset_data()
        self.mode = 'live'
        self.stop.clear()
        self.set_controls(True)
        self.status.set('CONECTANDO…')
        self.detail.set(f'{self.port.get().strip()} · 115200 baudios · consultando sensor…')
        self.note.set('Iniciando lectura y giro del sensor.')
        self.worker = threading.Thread(target=self.live_worker, args=(self.port.get().strip(),), daemon=True)
        self.worker.start()

    def disconnect(self):
        self.stop.set()
        if self.mode == 'simulation':
            self.mode = 'idle'
            self.reset_data()
            self.set_controls(False)
            self.status.set('DESCONECTADO')
        elif self.worker and self.worker.is_alive():
            self.status.set('DETENIENDO SENSOR…')
        else:
            self.mode = 'idle'
            self.reset_data()
            self.set_controls(False)
            self.status.set('DESCONECTADO')

    def simulate(self):
        if self.worker and self.worker.is_alive():
            return
        self.reset_data()
        self.mode = 'simulation'
        self.set_controls(True)
        self.status.set('SIMULACIÓN · DATOS SINTÉTICOS')
        self.detail.set('Entorno generado: habitación y objeto en movimiento · sin lectura de COM17')
        self.note.set('Los datos de este modo son simulados. Pulsa Desconectar y luego Conectar LiDAR para usar el sensor.')

    def toggle_pause(self):
        if not self.points:
            return
        self.paused = not self.paused
        self.pause_button.configure(text='Reanudar vista' if self.paused else 'Pausar vista')

    def close_detail(self):
        self.scale.set('0.5')
        self.note.set('Detalle cercano: radio de 50 cm. Escalas de 25, 50 y 75 cm disponibles. El zoom conserva las mediciones originales.')

    def draw_radar(self, width, height):
        image = Image.new('RGB', (width, height), BG)
        d = ImageDraw.Draw(image)
        cx, cy = width/2, height/2
        radius = max(20, min(width, height)/2-38)
        visible = float(self.scale.get())*1000
        threshold = float(self.near.get())*1000
        rotation = float(self.rotation.get())
        try:
            font = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 12)
            small = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 11)
        except OSError:
            font = small = ImageFont.load_default()
        for step in range(1, 5):
            r = radius*step/4
            d.ellipse((cx-r, cy-r, cx+r, cy+r), outline='#21384A', width=1)
            ring_mm = visible*step/4
            label = f'{ring_mm/10:g} cm' if visible <= 1000 else f'{ring_mm/1000:g} m'
            d.text((cx+6, cy-r+4), label, fill=MUTED, font=small)
        for angle in range(0, 360, 30):
            a = math.radians(angle)
            x, y = cx+radius*math.sin(a), cy-radius*math.cos(a)
            d.line((cx, cy, x, y), fill='#182A3B')
            d.text((cx+(radius+19)*math.sin(a), cy-(radius+19)*math.cos(a)), f'{angle}°', fill=MUTED, font=small, anchor='mm')
        r = min(radius, radius*threshold/visible)
        d.ellipse((cx-r, cy-r, cx+r, cy+r), outline='#703845')
        for angle, distance, quality in self.shown_points:
            if distance > visible:
                continue
            a = math.radians(angle+rotation)
            r = distance/visible*radius
            x, y = cx+r*math.sin(a), cy-r*math.cos(a)
            color = RED if distance < threshold else GREEN
            dot = 1 if visible <= 1000 else 2
            d.ellipse((x-dot, y-dot, x+dot, y+dot), fill=color)
        d.ellipse((cx-6, cy-6, cx+6, cy+6), fill=TEXT)
        d.polygon([(cx, cy-18), (cx-5, cy-10), (cx+5, cy-10)], fill=GREEN)
        caption = 'SIMULACIÓN' if self.mode == 'simulation' else 'ESCANEO REAL'
        if self.paused:
            caption += ' / VISTA PAUSADA'
        if self.mode == 'idle':
            caption = 'CONECTA EL LIDAR PARA COMENZAR'
        elif self.mode == 'recovering':
            caption = 'ENLACE INTERRUMPIDO / RECONECTANDO'
        elif self.mode == 'live' and time.monotonic()-self.last_scan > 2:
            caption = 'ESPERANDO DATOS DEL SENSOR'
        d.text((12, 10), caption, fill=ORANGE if self.mode == 'simulation' or self.paused else MUTED, font=font)
        if visible <= 1000:
            d.text((12, height-23), f'DETALLE CERCANO · radio {visible/10:g} cm · escala gráfica {visible/radius:.1f} mm/píxel', fill=MUTED, font=small)
        return image

    def tick(self):
        if self.closed:
            return
        while True:
            try:
                kind, value = self.events.get_nowait()
            except queue.Empty:
                break
            if kind == 'info':
                self.info = value
                self.detail.set(f'RPLIDAR {value["model_hex"]} · firmware {value["firmware"]} · HW {value["hardware"]} · salud {value["health"]} · {value["port"]} / {value["baud"]}')
            elif kind == 'scan':
                self.mode = 'live'
                self.points, self.hz, self.last_scan = value
                if self.status.get() != 'EN VIVO · SENSOR REAL':
                    self.note.set('Mueve una mano u objeto alrededor del sensor para ver cómo cambia el contorno. Espacio: pausar vista.')
                self.status.set('EN VIVO · SENSOR REAL')
            elif kind == 'retry':
                self.mode = 'recovering'
                self.status.set(f'RECONECTANDO · INTENTO {value["attempt"]}')
                self.note.set(f'{value["reason"]} Reintentando en {value["wait"]} s. Desconectar cancela la recuperación.')
                self.points, self.shown_points = [], []
                self.last_scan = 0
            elif kind == 'error':
                self.status.set('ERROR DE CONEXIÓN')
                self.note.set(value + ' Cierra otros programas que usen el puerto y vuelve a conectar.')
                self.points, self.shown_points = [], []
            elif kind == 'closed':
                self.mode = 'idle'
                self.set_controls(False)
                self.points, self.shown_points = [], []
                if self.stop.is_set():
                    self.status.set('DESCONECTADO')
                    self.note.set('Lectura detenida. Se envió la orden de parada al sensor.')
        if self.mode == 'simulation':
            self.points = simulated_scan(time.monotonic())
            self.hz, self.last_scan = 10, time.monotonic()
        fresh = self.mode in ('live', 'simulation') and time.monotonic()-self.last_scan < 2
        if self.mode == 'live' and self.last_scan and not fresh:
            self.status.set('SIN DATOS · ESPERANDO ENLACE')
        if fresh:
            if not self.paused:
                self.shown_points = list(self.points)
                self.shown_at = self.last_scan
                self.shown_hz = self.hz
            if self.shown_points:
                nearest = min(p[1] for p in self.shown_points)/1000
                self.metrics['distance'].set(f'{nearest*1000:.0f} mm' if nearest < 1 else f'{nearest:.2f} m')
                self.metrics['points'].set(str(len(self.shown_points)))
                self.metrics['hz'].set(f'{self.shown_hz:.1f} Hz')
                proximity = nearest < float(self.near.get())
                self.proximity.configure(text=('VISTA PAUSADA' if self.paused else ('OBJETO CERCANO' if proximity else 'FUERA DEL UMBRAL')), fg=ORANGE if self.paused else RED if proximity else GREEN)
            else:
                self.metrics['distance'].set('—')
                self.metrics['points'].set('0')
                self.metrics['hz'].set(f'{self.shown_hz:.1f} Hz')
                self.proximity.configure(text='VUELTA SIN RETORNOS', fg=MUTED)
        else:
            self.shown_points = []
            for var in self.metrics.values():
                var.set('—')
            self.proximity.configure(text='SIN DATOS ACTUALES', fg=MUTED)
        self.badge.configure(fg=ORANGE if self.mode in ('simulation', 'recovering') else GREEN if fresh else MUTED)
        width, height = max(200, self.radar.winfo_width()), max(200, self.radar.winfo_height())
        self.image = self.draw_radar(width, height)
        self.photo = ImageTk.PhotoImage(self.image)
        self.radar.configure(image=self.photo)
        self.root.after(66, self.tick)

    def capture(self):
        if not self.shown_points:
            self.note.set('Primero conecta el LiDAR y espera una vuelta válida, o inicia la simulación.')
            return
        try:
            folder = BASE / 'capturas'
            folder.mkdir(exist_ok=True)
            stamp = datetime.now().strftime('%Y%m%d_%H%M%S_%f')
            prefix = folder / (('SIMULACION_' if self.mode == 'simulation' else 'LIDAR_')+stamp)
            export_scan(prefix.with_suffix('.csv'), list(self.shown_points), float(self.rotation.get()))
            self.image.save(prefix.with_suffix('.png'))
            metadata = dict(timestamp=datetime.now().astimezone().isoformat(), source=self.mode, paused=self.paused,
                            sensor=self.info, view_radius_m=float(self.scale.get()), rotation_deg=float(self.rotation.get()),
                            threshold_m=float(self.near.get()), points=len(self.shown_points), hz=self.shown_hz,
                            scan_age_seconds=round(time.monotonic()-self.shown_at, 3))
            prefix.with_suffix('.json').write_text(json.dumps(metadata, indent=2, ensure_ascii=False), encoding='utf-8')
            self.note.set('Guardado CSV + PNG + JSON en capturas / '+prefix.name)
        except Exception as error:
            messagebox.showerror('No se pudo guardar', str(error))

    def close(self):
        self.stop.set()
        self.status.set('DETENIENDO SENSOR…')
        if self.worker and self.worker.is_alive():
            self.root.after(100, self.close)
        else:
            self.closed = True
            self.root.destroy()


def probe(port, seconds):
    stop = threading.Event()
    lidar = RPLidar(port)
    scans, total, last = 0, 0, []
    try:
        info = lidar.open()
        start = time.monotonic()
        for points, hz in lidar.scans(stop):
            scans += 1
            total += len(points)
            last = points
            if time.monotonic()-start >= seconds:
                break
        result = dict(sensor=info, seconds=round(time.monotonic()-start, 2), revolutions=scans,
                      valid_points=total, last_scan_points=len(last), hz=round(hz, 2),
                      min_mm=min((p[1] for p in last), default=None),
                      max_mm=max((p[1] for p in last), default=None),
                      discarded_bytes=lidar.parser.discarded)
        folder = BASE / 'capturas'
        folder.mkdir(exist_ok=True)
        (folder/'diagnostico.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
        export_scan(folder/'prueba_real.csv', last)
        print(json.dumps(result, indent=2))
    finally:
        lidar.close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description='Demo de LiDAR 360° para Windows')
    parser.add_argument('--port', default='COM17')
    parser.add_argument('--connect', action='store_true')
    parser.add_argument('--probe', action='store_true')
    parser.add_argument('--seconds', type=float, default=5)
    args = parser.parse_args()
    logging.basicConfig(filename=BASE/'lidar_demo.log', level=logging.INFO, format='%(asctime)s %(levelname)s %(message)s', encoding='utf-8')
    if args.probe:
        probe(args.port, args.seconds)
    else:
        root = tk.Tk()
        Demo(root, args.port, args.connect)
        root.mainloop()
