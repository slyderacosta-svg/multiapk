"""Review saved recordings after play. No device or network access."""
import json
import math
import time
from pathlib import Path
import tkinter as tk
from tkinter import ttk, filedialog, messagebox
import cv2
import numpy as np
from PIL import Image, ImageTk


FIELDS = ("Pantalla", "Reloj", "Elixir", "Cartas visibles", "Unidades y torres", "Notas")
SCREENS = ("Sin revisar", "Menú", "Oferta", "Carga", "Batalla", "Resultado", "Otra")


def sample_indices(count, fps, seconds=2):
    if count <= 0 or not math.isfinite(fps) or fps <= 0 or seconds <= 0:
        raise ValueError("Invalid video metadata")
    stride = max(1, round(fps * seconds))
    return list(range(0, count, stride))[:10000]


def compare_frames(a, b):
    """Global visual change only; not a game event or object classifier."""
    def small(x):
        return cv2.resize(cv2.cvtColor(x, cv2.COLOR_BGR2GRAY), (64, 64), interpolation=cv2.INTER_AREA)
    return round(float(np.mean(cv2.absdiff(small(a), small(b)))) / 255, 4)


def make_report(meta, observations):
    return {"schema": "offline-replay-review/v1", "video": meta,
            "reviewed_samples": len(observations),
            "observations": [observations[k] for k in sorted(observations)],
            "warning": "Manual annotations, not automatic predictions; no accuracy claim."}


class ReplayLab:
    def __init__(self, parent):
        self.window = tk.Toplevel(parent)
        self.window.title("Laboratorio de repeticiones — V3.4")
        self.window.geometry("850x700")
        self.window.protocol("WM_DELETE_WINDOW", self.close)
        self.cap = None
        self.meta = {}
        self.frames = []
        self.notes = {}
        self.current = None
        self.photo = None
        self.status = tk.StringVar(value="Abre una grabación guardada. Sin conexión al juego.")
        bar = ttk.Frame(self.window)
        bar.pack(fill="x", padx=10, pady=6)
        ttk.Button(bar, text="Abrir video", command=self.open_video).pack(side="left")
        ttk.Button(bar, text="Anterior", command=lambda: self.move(-1)).pack(side="left")
        ttk.Button(bar, text="Siguiente", command=lambda: self.move(1)).pack(side="left")
        ttk.Button(bar, text="Exportar JSON", command=self.export).pack(side="right")
        self.position = tk.IntVar(value=0)
        self.scale = tk.Scale(self.window, from_=0, to=0, orient="horizontal", variable=self.position,
                              command=self.on_seek, showvalue=False)
        self.scale.pack(fill="x", padx=10)
        ttk.Label(self.window, textvariable=self.status, wraplength=800).pack(fill="x", padx=10)
        body = ttk.Frame(self.window)
        body.pack(fill="both", expand=True, padx=10, pady=6)
        self.canvas = tk.Label(body)
        self.canvas.pack(side="left", expand=True, fill="both")
        panel = ttk.Frame(body, padding=8)
        panel.pack(side="right", fill="y")
        self.vars = {}
        for field in FIELDS:
            ttk.Label(panel, text=field).pack(anchor="w", pady=(8, 1))
            v = tk.StringVar(value="Sin revisar" if field == "Pantalla" else "")
            self.vars[field] = v
            if field == "Pantalla":
                ttk.Combobox(panel, textvariable=v, values=SCREENS, state="readonly", width=33).pack()
            else:
                ttk.Entry(panel, textvariable=v, width=35).pack()
        ttk.Button(panel, text="Guardar observación", command=self.save).pack(fill="x", pady=12)
        ttk.Label(panel, text="Etiquetas manuales.\nNo son predicciones del motor.", wraplength=250).pack()
        self.last_frame = None

    def open_video(self):
        path = filedialog.askopenfilename(parent=self.window, filetypes=[("Videos", "*.mp4 *.mkv *.avi *.mov"), ("Todos", "*.*")])
        if not path:
            return
        if self.notes and not messagebox.askyesno("Cambiar video", "Las observaciones sin exportar pueden perderse. ¿Continuar?", parent=self.window):
            return
        cap = cv2.VideoCapture(path)
        try:
            if not cap.isOpened():
                raise ValueError("No se pudo abrir el video")
            fps = cap.get(cv2.CAP_PROP_FPS)
            count = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
            frames = sample_indices(count, fps)
            if not frames:
                raise ValueError("Video vacío")
        except Exception as e:
            cap.release()
            messagebox.showerror("Video", str(e), parent=self.window)
            return
        if self.cap:
            self.cap.release()
        self.cap = cap
        self.meta = {"name": Path(path).name, "fps_nominal": fps, "frame_count": count,
                     "duration_estimate_s": round(count / fps, 3), "sample_interval_s": 2,
                     "timestamps": "estimated from nominal FPS"}
        self.frames, self.notes = frames, {}
        self.current, self.last_frame = None, None
        self.scale.configure(to=len(frames)-1)
        self.position.set(0)
        self.show(0)

    def on_seek(self, value):
        if self.cap:
            self.show(int(float(value)))

    def move(self, delta):
        if self.frames:
            index = min(len(self.frames)-1, max(0, self.position.get()+delta))
            self.position.set(index)
            self.show(index)

    def show(self, index):
        if not self.cap or not 0 <= index < len(self.frames):
            return
        if self.current == index:
            return
        if self.current is not None:
            self.save(quiet=True)
        frame_index = self.frames[index]
        start = time.perf_counter()
        self.cap.set(cv2.CAP_PROP_POS_FRAMES, frame_index)
        ok, frame = self.cap.read()
        if not ok:
            self.status.set("No se pudo decodificar esta muestra.")
            return
        delta = compare_frames(self.last_frame, frame) if self.last_frame is not None else None
        self.last_frame = frame
        h, w = frame.shape[:2]
        factor = min(380/w, 515/h, 1)
        preview = cv2.resize(frame, (max(1, round(w*factor)), max(1, round(h*factor))), interpolation=cv2.INTER_AREA)
        self.photo = ImageTk.PhotoImage(Image.fromarray(cv2.cvtColor(preview, cv2.COLOR_BGR2RGB)))
        self.canvas.configure(image=self.photo)
        self.current = index
        item = self.notes.get(frame_index, {}).get("labels", {})
        for k, v in self.vars.items():
            v.set(item.get(k, "Sin revisar" if k == "Pantalla" else ""))
        self.current_metrics = {"frame_index": frame_index, "nominal_seconds": round(frame_index/self.meta["fps_nominal"],3),
                                "width": w, "height": h,
                                "preview_ms": round((time.perf_counter()-start)*1000,1),
                                "change_vs_previous_view": delta}
        self.status.set(f"Muestra {index+1}/{len(self.frames)} | {self.current_metrics['nominal_seconds']:.1f} s | {w}x{h} | {self.current_metrics['preview_ms']} ms")

    def save(self, quiet=False):
        if self.current is None:
            return
        labels = {k: v.get().strip() for k,v in self.vars.items()}
        if labels["Pantalla"] == "Sin revisar" and not any(labels[k] for k in FIELDS[1:]):
            self.notes.pop(self.frames[self.current], None)
        else:
            self.notes[self.frames[self.current]] = dict(self.current_metrics, labels=labels)
        if not quiet:
            self.status.set(f"Observaciones guardadas en memoria: {len(self.notes)}")

    def export(self):
        if not self.meta:
            return
        self.save(quiet=True)
        path = filedialog.asksaveasfilename(parent=self.window, defaultextension=".json", filetypes=[("JSON","*.json")])
        if path:
            try:
                with open(path, "w", encoding="utf-8") as f:
                    json.dump(make_report(self.meta, self.notes), f, ensure_ascii=False, indent=2)
                self.status.set("Informe guardado localmente.")
            except OSError as e:
                messagebox.showerror("Exportación", str(e), parent=self.window)

    def close(self):
        self.save(quiet=True)
        if self.notes and not messagebox.askyesno("Cerrar", "Exporta primero si deseas conservar las observaciones. ¿Cerrar?", parent=self.window):
            return
        if self.cap:
            self.cap.release()
        self.window.destroy()


def self_test():
    assert sample_indices(100, 10) == [0,20,40,60,80]
    a = np.zeros((20,30,3), dtype=np.uint8)
    b = np.full_like(a,255)
    assert compare_frames(a,a) == 0 and compare_frames(a,b) == 1
    report = make_report({"name":"test.mp4"}, {20:{"frame_index":20},0:{"frame_index":0}})
    assert report["reviewed_samples"] == 2 and report["observations"][0]["frame_index"] == 0
    print("PASS: replay sample indexing, visual difference, report ordering")


if __name__ == "__main__":
    self_test()
