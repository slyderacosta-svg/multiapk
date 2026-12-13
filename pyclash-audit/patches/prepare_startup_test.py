"""Prepare an isolated, non-playing startup test distribution."""
from pathlib import Path
import ast

def replace_once(path, old, new):
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        raise RuntimeError(f"Unexpected upstream source: {path}")
    path.write_text(text.replace(old, new), encoding="utf-8")

p = Path("pyclashbot/bot/worker.py")
s = p.read_text(encoding="utf-8")
start = s.index("    def run(self) -> None:")
end = s.index("\n\nclass _StoppableProcess", start)
s = s[:start] + '''    def run(self) -> None:
        """Startup test only: no app launch, taps or game jobs."""
        attach_worker_file_logging(self.session_log_path)
        logger = ProcessLogger(self.stats_queue)
        try:
            if self.jobs.get("emulator") != EmulatorType.ADB:
                logger.change_status("Native display test requires ADB Device.")
                return
            from pyclashbot.native_capture_test import NativeCapture, fit_preview
            capture = NativeCapture(self.jobs.get(UIField.ADB_SERIAL.value))
            logger.log("NATIVE DISPLAY TEST: no screen settings changes, app launch, input or game jobs.")
            for _ in range(60):
                if self.shutdown_event.is_set():
                    break
                image = capture.screenshot()
                preview, (w, h) = fit_preview(image)
                logger.change_status(f"Native {image.shape[1]}x{image.shape[0]} | preview {w}x{h} | read only")
                if self.shutdown_event.wait(1):
                    break
        except Exception as err:
            logger.error(str(err))
        finally:
            logger.change_status("Native display test ended; no display changes sent.")
''' + s[end:]
# Give the worker a chance to restore screen settings before terminating.
s = s.replace("    process.terminate()  # SIGTERM / TerminateProcess", "    process.join(timeout=12.0)\n    if not process.is_alive():\n        return\n    process.terminate()  # SIGTERM / TerminateProcess")
p.write_text(s, encoding="utf-8")
p = Path("pyclashbot/__main__.py")
s = p.read_text(encoding="utf-8")
start = s.index("    def _on_adb_set_size(self)")
end = s.index("    def run(self, start_on_run:", start)
s = s[:start] + '''    def _on_adb_set_size(self) -> None:
        self.logger.change_status("Disabled in native display test.")

    def _on_adb_reset_size(self) -> None:
        self.logger.change_status("Disabled in native display test; use Android settings if needed.")

''' + s[end:]
p.write_text(s, encoding="utf-8")
p = Path("pyclashbot/interface/ui.py")
replace_once(p, '        self._create_misc_tab()', '        self._create_misc_tab()\\n        from pyclashbot.replay_lab import ReplayLab\\n        replay_tab = ttk.Frame(self.notebook)\\n        self.notebook.add(replay_tab, text="Replay")\\n        ttk.Button(replay_tab, text="Abrir laboratorio de repeticiones", command=lambda: ReplayLab(self)).pack(padx=12, pady=12)\\n        ttk.Label(replay_tab, text="Analiza videos guardados. Sin control del juego.").pack(padx=12, pady=8)')
replace_once(p, '_NOTEBOOK_TAB_COUNT = 4', '_NOTEBOOK_TAB_COUNT = 5')
p = Path("scripts/setup_msi.py")
replace_once(p, 'PROJECT_NAME = "py-clash-bot"', 'PROJECT_NAME = "py-clash-startup-test"')
replace_once(p, 'DESCRIPTION = "Automated Clash Royale"', 'DESCRIPTION = "Native display and offline replay lab v3.4"')
replace_once(p, 'UPGRADE_CODE = "{494bebef-6fc5-42e5-98c8-d0b2e339750e}"', 'UPGRADE_CODE = "{E2B50390-2B65-4A4D-B6D7-BB805F78E432}"')
replace_once(p, '    uac_admin=True,', '    uac_admin=False,')
replace_once(p, '        ROOT_DIR / "pyclashbot" / "__version__",', '        ROOT_DIR / "pyclashbot" / "__version__",\n        ROOT_DIR / "LICENSE",\n        ROOT_DIR / "MODIFICATIONS.md",')
replace_once(p, '    name=PROJECT_NAME,', '    name=PROJECT_NAME,\n    version="3.4.0",')
# Validate that the worker entrypoint cannot dispatch the game state loop.
tree = ast.parse(Path("pyclashbot/bot/worker.py").read_text(encoding="utf-8"))
worker = next(n for n in tree.body if isinstance(n, ast.ClassDef) and n.name == "WorkerProcess")
run = next(n for n in worker.body if isinstance(n, ast.FunctionDef) and n.name == "run")
assert not any(isinstance(n, ast.Attribute) and n.attr in {"_run_bot_loop", "_setup_emulator", "restart", "click", "start_app", "adb"} for n in ast.walk(run))
print("Startup-only worker static guard passed")
