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
        emulator = None
        try:
            if self.jobs.get("emulator") != EmulatorType.ADB:
                logger.change_status("Startup test requires ADB Device.")
                return
            from pyclashbot.emulators.adb import AdbController
            from pyclashbot.bot.state_detect import check_if_on_clash_main_menu
            emulator = AdbController(logger=logger, device_serial=self.jobs.get(UIField.ADB_SERIAL.value))
            logger.log("STARTUP TEST ONLY: no automatic game actions. Open the desired screen manually.")
            for _ in range(60):
                if self.shutdown_event.is_set():
                    break
                recognized = check_if_on_clash_main_menu(emulator)
                logger.change_status("Read-only menu test: " + ("recognized" if recognized else "not recognized"))
                if self.shutdown_event.wait(1):
                    break
        except Exception as err:
            logger.error(str(err))
        finally:
            if emulator is not None:
                emulator.stop()
            logger.change_status("Startup test ended; check display restoration.")
''' + s[end:]
# Give the worker a chance to restore screen settings before terminating.
s = s.replace("    process.terminate()  # SIGTERM / TerminateProcess", "    process.join(timeout=12.0)\n    if not process.is_alive():\n        return\n    process.terminate()  # SIGTERM / TerminateProcess")
p.write_text(s, encoding="utf-8")
p = Path("scripts/setup_msi.py")
replace_once(p, 'PROJECT_NAME = "py-clash-bot"', 'PROJECT_NAME = "py-clash-startup-test"')
replace_once(p, 'DESCRIPTION = "Automated Clash Royale"', 'DESCRIPTION = "Read-only startup and screen restoration test"')
replace_once(p, 'UPGRADE_CODE = "{494bebef-6fc5-42e5-98c8-d0b2e339750e}"', 'UPGRADE_CODE = "{E2B50390-2B65-4A4D-B6D7-BB805F78E432}"')
replace_once(p, '    uac_admin=True,', '    uac_admin=False,')
replace_once(p, '        ROOT_DIR / "pyclashbot" / "__version__",', '        ROOT_DIR / "pyclashbot" / "__version__",\n        ROOT_DIR / "LICENSE",\n        ROOT_DIR / "MODIFICATIONS.md",')
# Validate that the worker entrypoint cannot dispatch the game state loop.
tree = ast.parse(Path("pyclashbot/bot/worker.py").read_text(encoding="utf-8"))
worker = next(n for n in tree.body if isinstance(n, ast.ClassDef) and n.name == "WorkerProcess")
run = next(n for n in worker.body if isinstance(n, ast.FunctionDef) and n.name == "run")
assert not any(isinstance(n, ast.Attribute) and n.attr in {"_run_bot_loop", "_setup_emulator", "restart", "click", "start_app", "adb"} for n in ast.walk(run))
print("Startup-only worker static guard passed")
