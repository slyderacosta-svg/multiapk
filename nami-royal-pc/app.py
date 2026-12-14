import sys, time, json, threading
from pathlib import Path
from statistics import median
import cv2
import psutil
from PySide6.QtCore import QThread, Signal, Qt
from PySide6.QtGui import QImage,QPixmap
from PySide6.QtWidgets import (QApplication,QMainWindow,QWidget,QVBoxLayout,QHBoxLayout,
    QPushButton,QLabel,QFileDialog,QSpinBox,QPlainTextEdit,QMessageBox)
from core import Detection,Tracker,Elixir,History,read_annotations,update_elixir
from catalog import Catalog

ROOT=Path(__file__).resolve().parent
DATA=ROOT/"data"
DATA.mkdir(exist_ok=True)

class Worker(QThread):
    preview=Signal(QImage,str)
    report=Signal(str)
    def __init__(self,video,manifest,annotations,threads):
        super().__init__()
        self.video=video; self.manifest=manifest; self.annotations=annotations; self.threads=threads
        self.cancel=threading.Event()
    def run(self):
        cap=None; store=None; sid=None
        try:
            annotations=read_annotations(self.annotations)
            catalog=Catalog.from_cache(DATA/"catalog.json")
            detector=None
            if self.manifest:
                from vision import Detector
                detector=Detector(self.manifest,self.threads)
            if not detector and not annotations: raise ValueError("Selecciona un modelo o anotaciones.")
            cap=cv2.VideoCapture(self.video)
            if not cap.isOpened(): raise ValueError("No se pudo abrir el video")
            fps=cap.get(cv2.CAP_PROP_FPS)
            if not fps or fps<=0: raise ValueError("FPS de archivo no disponibles")
            store=History(DATA/"royal.sqlite3")
            sid=store.start(str(self.video),detector.name if detector else "annotations")
            tr=Tracker(); states={"self":Elixir(),"enemy":Elixir()}
            proc=psutil.Process(); proc.cpu_percent(None)
            start=time.perf_counter(); last_ui=0.; idx=0; lat=[]; peak=0; cpu=[]; warnings=[]
            last_events={}; predictions={}
            while not self.cancel.is_set():
                ok,frame=cap.read()
                if not ok: break
                t=idx/fps; row=annotations.get(idx,{})
                clock=time.perf_counter()
                if "detections" in row:
                    detections=[Detection(d["label"],tuple(d["box"]),d.get("confidence",1.),d.get("side","unknown"))
                                for d in row["detections"]]
                elif detector: detections=detector.detect(frame)
                else: detections=[]
                tracked=tr.update(detections,t)
                ms=(time.perf_counter()-clock)*1000; lat.append(ms)
                values,issues=update_elixir(states,row,t,catalog)
                warnings.extend(issues)
                for event in row.get("plays",[]):
                    side,label=event["side"],event["label"]
                    store.event(sid,t,side,label,"annotated")
                    last_events[side]=label
                    predictions[side]=store.predict(sid,side,label)
                store.frame(sid,idx,t,tracked,values,ms)
                if idx%60==0: store.db.commit()
                peak=max(peak,proc.memory_info().rss)
                now=time.perf_counter()
                if now-last_ui>=.20:
                    cpu.append(proc.cpu_percent(None))
                    for track in tracked:
                        d=track.detection; x1,y1,x2,y2=map(int,d.box)
                        cv2.rectangle(frame,(x1,y1),(x2,y2),(60,230,170),2)
                        cv2.putText(frame,f"{track.id}: {d.label}",(x1,max(14,y1-5)),cv2.FONT_HERSHEY_SIMPLEX,.5,(60,230,170),1)
                    rgb=cv2.cvtColor(frame,cv2.COLOR_BGR2RGB)
                    h,w=rgb.shape[:2]
                    img=QImage(rgb.data,w,h,rgb.strides[0],QImage.Format.Format_RGB888).copy()
                    self.preview.emit(img,f"Cuadro {idx} | {t:.2f} s | {ms:.1f} ms | RAM {peak/1024**2:.0f} MiB\n"
                        +json.dumps(values,ensure_ascii=False)+"\nHistorial: "+json.dumps(predictions,ensure_ascii=False))
                    last_ui=now
                idx+=1
            elapsed=time.perf_counter()-start
            status="cancelled" if self.cancel.is_set() else "complete"
            store.finish(sid,status)
            sorted_lat=sorted(lat)
            report=dict(session=sid,status=status,frames=idx,seconds=elapsed,
                        throughput_fps=idx/max(elapsed,.001),p50_ms=median(lat) if lat else None,
                        p95_ms=sorted_lat[min(len(lat)-1,int(.95*len(lat)))] if lat else None,
                        peak_sampled_rss_mib=peak/1024**2,cpu_process_pct_mean=sum(cpu)/len(cpu) if cpu else None,
                        threads=self.threads,model=detector.name if detector else "annotations",
                        catalog=catalog.metadata if catalog else None,
                        warnings=warnings[:100],prediction=predictions)
            (DATA/f"report-{sid}.json").write_text(json.dumps(report,indent=2,ensure_ascii=False),encoding="utf-8")
            self.report.emit(json.dumps(report,indent=2,ensure_ascii=False))
        except Exception as e:
            if store and sid is not None: store.finish(sid,"failed")
            self.report.emit("ERROR: "+str(e))
        finally:
            if cap: cap.release()
            if store: store.close()

class Window(QMainWindow):
    def __init__(self):
        super().__init__(); self.setWindowTitle("Nami Royal PC | v0.2")
        self.resize(1080,760); self.paths={"video":"","manifest":"","annotations":""}; self.worker=None
        root=QWidget(); self.setCentralWidget(root); layout=QVBoxLayout(root)
        bar=QHBoxLayout(); layout.addLayout(bar)
        self.buttons=[]
        for key,name,filter_ in [("video","Video","Video (*.mp4 *.mkv *.avi *.mov)"),
            ("manifest","Modelo ONNX","JSON (*.json)"),("annotations","Anotaciones","JSON (*.json)")]:
            btn=QPushButton(name); btn.clicked.connect(lambda checked=False,k=key,f=filter_:self.choose(k,f)); bar.addWidget(btn)
            self.buttons.append(btn)
        demo=QPushButton("Demo sintetica"); demo.clicked.connect(self.load_demo); bar.addWidget(demo)
        self.buttons.append(demo)
        bar.addWidget(QLabel("Hilos CPU"))
        self.threads=QSpinBox(); self.threads.setRange(1,32); self.threads.setValue(12); bar.addWidget(self.threads)
        self.start=QPushButton("Analizar"); self.start.clicked.connect(self.run_analysis); bar.addWidget(self.start)
        self.stop=QPushButton("Detener"); self.stop.setEnabled(False); self.stop.clicked.connect(self.stop_analysis); bar.addWidget(self.stop)
        self.files=QLabel("Selecciona video y modelo especializado o anotaciones."); self.files.setWordWrap(True); layout.addWidget(self.files)
        self.view=QLabel("NAMI ROYAL"); self.view.setAlignment(Qt.AlignmentFlag.AlignCenter); self.view.setMinimumHeight(340); layout.addWidget(self.view,1)
        self.state=QLabel("Sin iniciar"); self.state.setWordWrap(True); layout.addWidget(self.state)
        self.log=QPlainTextEdit(); self.log.setReadOnly(True); self.log.setMaximumHeight(180); layout.addWidget(self.log)
        self.setStyleSheet("QWidget{background:#141827;color:#eee;} QPushButton{background:#49358c;padding:8px;border-radius:5px;} QPlainTextEdit{background:#080c15;}")
    def choose(self,key,filter_):
        file,_=QFileDialog.getOpenFileName(self,key,"",filter_)
        if file: self.paths[key]=file
        self.files.setText(" | ".join(f"{k}: {Path(v).name if v else '—'}" for k,v in self.paths.items()))
    def load_demo(self):
        try:
            from demo import make_demo
            video, annotations=make_demo(DATA)
            self.paths={"video":str(video),"manifest":"","annotations":str(annotations)}
            self.files.setText("Demo sintetica: datos ficticios; no valida precision real.")
        except Exception as exc:
            QMessageBox.warning(self,"Demo",str(exc))
    def run_analysis(self):
        if not self.paths["video"] or not (self.paths["manifest"] or self.paths["annotations"]):
            QMessageBox.warning(self,"Faltan datos","Selecciona video y modelo o anotaciones."); return
        self.worker=Worker(**self.paths,threads=self.threads.value())
        self.worker.preview.connect(self.show_preview); self.worker.report.connect(self.log.setPlainText)
        self.worker.finished.connect(self.done)
        self.start.setEnabled(False); self.stop.setEnabled(True)
        for b in self.buttons: b.setEnabled(False)
        self.worker.start()
    def show_preview(self,img,status):
        self.view.setPixmap(QPixmap.fromImage(img).scaled(self.view.size(),Qt.AspectRatioMode.KeepAspectRatio,Qt.TransformationMode.SmoothTransformation))
        self.state.setText(status)
    def stop_analysis(self):
        if self.worker: self.worker.cancel.set()
    def done(self):
        self.start.setEnabled(True); self.stop.setEnabled(False)
        for b in self.buttons: b.setEnabled(True)
    def closeEvent(self,event):
        if self.worker and self.worker.isRunning():
            self.worker.cancel.set(); event.ignore()
            self.state.setText("Deteniendo análisis; vuelve a cerrar al finalizar.")
        else: event.accept()

if __name__=="__main__":
    app=QApplication(sys.argv); w=Window(); w.show(); sys.exit(app.exec())
