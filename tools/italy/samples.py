"""Export the exact four proposed envelopes and matching examples. Standard library only."""
from copy import deepcopy
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "docs/ITALY_VLS_PRO_INPUTS.md"
SAMPLES = [json.loads(block) for block in re.findall(r"```json\s+(.*?)```", SOURCE.read_text(encoding="utf-8"), re.S)]


def examples():
    flow, level, doa, sound, ok, error = SAMPLES
    invalid = deepcopy(doa)
    invalid["messageId"] = error["payload"]["sourceMsgId"]
    invalid["payload"].update(record_id="doa-invalid-001", doa_angle=360)
    assert ok["payload"]["sourceMsgId"] == flow["messageId"]
    return {"A-flow": flow, "B-level": level, "C-doa": doa, "D-sound": sound, "E-ack-200": ok,
            "F-invalid-angle": invalid, "G-ack-400": error}


if __name__ == "__main__":
    out = ROOT / "codex/italy-acceptance/samples"
    out.mkdir(parents=True, exist_ok=True)
    for name, message in examples().items():
        (out / (name + ".json")).write_text(json.dumps(message, ensure_ascii=False, indent=2) + "\n",
                                          encoding="utf-8", newline="\n")
        print(name, message["msgDir"], message["subBizType"])
