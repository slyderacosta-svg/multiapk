"""Build the original engine in one-match manual-entry test mode."""
from pathlib import Path
import ast

def replace_once(path, old, new):
    p=Path(path)
    s=p.read_text(encoding="utf-8")
    if s.count(old)!=1:
        raise RuntimeError("Unexpected upstream source: "+str(p)+" / "+old[:80])
    p.write_text(s.replace(old,new),encoding="utf-8")

def replace_range(path, first, last, value):
    p=Path(path)
    s=p.read_text(encoding="utf-8")
    a=s.index(first);b=s.index(last,a)
    p.write_text(s[:a]+value+s[b:],encoding="utf-8")

replace_range("pyclashbot/bot/worker.py","    def run(self) -> None:","\n\nclass _StoppableProcess",'''    def run(self) -> None:
        attach_worker_file_logging(self.session_log_path)
        logger = ProcessLogger(self.stats_queue)
        controller = None
        try:
            if self.jobs.get("emulator") != EmulatorType.ADB:
                raise ValueError("Select ADB Device for the single-match test.")
            from pyclashbot.native_friendly import NativeFriendlyController, SessionStopped
            from pyclashbot.bot.fight import _fight_loop
            controller = NativeFriendlyController(self.jobs.get(UIField.ADB_SERIAL.value), self.shutdown_event)
            controller.start_capture(logger)
            controller.wait_for_battle(logger)
            logger.change_status("Friendly test: original fight engine")
            _fight_loop(controller, logger, False, "Classic 1v1")
        except SessionStopped as err:
            logger.change_status(str(err))
            logger.log(str(err))
        except Exception as err:
            logger.error(str(err))
            traceback.print_exc()
        finally:
            if controller is not None:
                logger.log(controller.report())
                controller.close()
            logger.log("Single match test ended. No matchmaking or restart.")
            logger.flush()
''')
replace_once("pyclashbot/bot/state_detect.py",'    iar_bgr = emulator.screenshot() if image is None else image','    if getattr(emulator, "native_friendly", False):\n        emulator.screenshot()\n        return True\n    iar_bgr = emulator.screenshot() if image is None else image')
replace_once("pyclashbot/bot/state_detect.py",'    if pixel_is_equal(\n        iar[ELIXIR_COORDS[elixir_count - 1][0], ELIXIR_COORDS[elixir_count - 1][1]],','    if getattr(emulator, "native_friendly", False):\n        from pyclashbot.native_friendly import elixir\n        return elixir(emulator.last) >= elixir_count\n    if pixel_is_equal(\n        iar[ELIXIR_COORDS[elixir_count - 1][0], ELIXIR_COORDS[elixir_count - 1][1]],')
replace_once("pyclashbot/bot/card_detection.py",'    for i, coords in enumerate(card_coords):','    if getattr(emulator, "native_friendly", False):\n        from pyclashbot.native_friendly import available\n        return available(emulator.last)\n    for i, coords in enumerate(card_coords):')
replace_once("pyclashbot/bot/card_detection.py",'def is_hero_champion_ability_visible(emulator) -> bool:\n    iar = emulator.screenshot()','def is_hero_champion_ability_visible(emulator) -> bool:\n    if getattr(emulator, "native_friendly", False):\n        return False\n    iar = emulator.screenshot()')
replace_once("pyclashbot/bot/fight.py",'    get_play_coords_for_card,','    get_play_coords_for_card,\n    identify_hand_cards,\n    get_card_group,')
replace_once("pyclashbot/bot/fight.py",'    card_index = select_card_index(card_indices, last_three_cards)','    if getattr(emulator, "native_friendly", False):\n        card_indices = [i for i in card_indices if get_card_group(identify_hand_cards(emulator,i)) != "No group"]\n        if not card_indices:\n            logger.change_status("No confidently identified playable card; waiting")\n            time.sleep(.5)\n            return False\n    card_index = select_card_index(card_indices, last_three_cards)')
replace_once("pyclashbot/bot/fight.py",'    if random.randint(0, 9) == 1:\n        send_emote(emulator, logger)','    if not getattr(emulator, "native_friendly", False) and random.randint(0, 9) == 1:\n        send_emote(emulator, logger)')
replace_once("pyclashbot/bot/fight.py",'    emulator.click(play_coord[0], play_coord[1])\n    click_and_play_card_time_taken','    if getattr(emulator, "native_friendly", False):\n        time.sleep(.15)\n    emulator.click(play_coord[0], play_coord[1])\n    click_and_play_card_time_taken')
replace_once("pyclashbot/__main__.py",'    if has_no_jobs_selected(job_dictionary):','    if job_dictionary.get("emulator") != EmulatorType.ADB:')
replace_once("pyclashbot/__main__.py",'        values = self.ui.get_all_values()\n\n        # Create fresh multiprocessing','        from tkinter import messagebox\n        if not messagebox.askyesno("Single friendly test", "Enter one friendly match manually with a consenting friend. No automatic matchmaking. Continue only where automation is authorized. Start the test?"):\n            return\n        values = self.ui.get_all_values()\n\n        # Create fresh multiprocessing')
replace_range("pyclashbot/__main__.py","    def _on_adb_set_size(self)","    def run(self, start_on_run:",'''    def _on_adb_set_size(self) -> None:
        self.logger.change_status("Disabled: native screen preserved.")

    def _on_adb_reset_size(self) -> None:
        self.logger.change_status("Disabled: native screen preserved.")

''')
replace_once("pyclashbot/interface/ui.py",'        return has_start_ready_job(self.get_all_values())','        return self.emulator_var.get() == EmulatorType.ADB')
replace_once("pyclashbot/interface/ui.py",'        self._create_misc_tab()','        self._create_misc_tab()\n        self.notebook.hide(self.jobs_tab)\n        self.notebook.select(self.emulator_tab)')
replace_once("scripts/setup_msi.py",'PROJECT_NAME = "py-clash-bot"','PROJECT_NAME = "py-clash-startup-test"')
replace_once("scripts/setup_msi.py",'DESCRIPTION = "Automated Clash Royale"','DESCRIPTION = "Original engine single friendly test"')
replace_once("scripts/setup_msi.py",'UPGRADE_CODE = "{494bebef-6fc5-42e5-98c8-d0b2e339750e}"','UPGRADE_CODE = "{E2B50390-2B65-4A4D-B6D7-BB805F78E432}"')
replace_once("scripts/setup_msi.py",'    uac_admin=True,','    uac_admin=False,')
replace_once("scripts/setup_msi.py",'        ROOT_DIR / "pyclashbot" / "__version__",','        ROOT_DIR / "pyclashbot" / "__version__",\n        ROOT_DIR / "LICENSE",\n        ROOT_DIR / "MODIFICATIONS.md",')
replace_once("scripts/setup_msi.py",'"PY-CLA~1|py-clash-bot"','"PY-CLA~1|py-clash-startup-test"')
replace_once("pyclashbot/bot/fight.py",'        elixir_amount = battle_strategy.select_elixir_amount()\n        wait_threshold, play_threshold = battle_strategy.get_thresholds()','        elixir_amount = battle_strategy.select_elixir_amount()\n        if getattr(emulator, "native_friendly", False):\n            elixir_amount = min(elixir_amount, 6)\n        wait_threshold, play_threshold = battle_strategy.get_thresholds()')
# Separate actual completed plays from retries in session logs.
p=Path("pyclashbot/bot/fight.py")
s=p.read_text(encoding="utf-8")
old='''        if play_a_card(emulator, logger, recording_flag, battle_strategy) is False:
            logger.change_status("Failed to play a card, retrying...")
        # play_time_taken = str(time.time() - play_start_time)[:4]
        logger.change_status(
            f"Made a play in {str(time.time() - play_start_time)[:4]}s",
        )'''
new='''        if play_a_card(emulator, logger, recording_flag, battle_strategy) is False:
            logger.change_status("Failed to play a card, retrying...")
        else:
            logger.change_status(
                f"Made a play in {str(time.time() - play_start_time)[:4]}s",
            )'''
if s.count(old)!=1:
    raise RuntimeError("Unexpected upstream play logging")
p.write_text(s.replace(old,new),encoding="utf-8")
tree=ast.parse(Path("pyclashbot/bot/worker.py").read_text(encoding="utf-8"))
worker=next(n for n in tree.body if isinstance(n,ast.ClassDef) and n.name=="WorkerProcess")
run=next(n for n in worker.body if isinstance(n,ast.FunctionDef) and n.name=="run")
assert not any(isinstance(n,ast.Attribute) and n.attr in {"_run_bot_loop","_setup_emulator","restart","start_app","adb"} for n in ast.walk(run))
print("Prepared upstream engine, one manually entered match only.")
