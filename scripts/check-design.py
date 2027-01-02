#!/usr/bin/env python3
"""Guard the shared Voice design layer against accidental per-screen styling."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
app = root / "app/src/main"
source = app / "java/com/localdictation/app"
values = ET.parse(app / "res/values/voice.xml").getroot()
colors = {node.attrib["name"] for node in values if node.tag == "color"}
errors = []
ui = ["MainActivity.kt", "DictionaryDialog.kt", "ModelCatalogDialog.kt",
      "UpdateController.kt", "DictationAccessibilityService.kt"]
for path in source.glob("*.kt"):
    text = path.read_text(encoding="utf-8")
    if path.name != "VoiceDesign.kt" and "AlertDialog.Builder(" in text:
        errors.append(f"{path.name}: use VoiceDesign.dialog()")
    if path.name in ui and re.search(r"0x[0-9a-fA-F]{6,8}\b|Color\.(?:WHITE|BLACK|GRAY|DKGRAY|rgb)\b", text):
        errors.append(f"{path.name}: use semantic palette from VoiceDesign")
    for color in re.findall(r"R\.color\.(voice_[a-z_]+)", text):
        if color not in colors and color != "voice_button_text":
            errors.append(f"{path.name}: undefined color {color}")
for path in (app / "res").rglob("*.xml"):
    try:
        ET.parse(path)
    except ET.ParseError as exc:
        errors.append(f"{path.name}: {exc}")
if errors:
    raise SystemExit("\n".join(errors))
print("Voice design checks passed")
