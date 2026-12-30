"""v2.2 fixture camera for local Pro only. No audio, images or actual device traffic."""
import argparse
import copy
from datetime import datetime, timezone, timedelta
from math import sin
import queue
import time
from uuid import uuid4
from lab import Client, SAMPLES, TOPIC

CAM = "cam-demo-01"
SECOND = "cam-demo-02"
CAPS = dict(configuration_supported=True, execution_supported=True, max_rules=24, max_enabled_rules=8,
            event_types=["passenger_flow"], execution_event_types=["passenger_flow"],
            people_flow_region_supported=True, people_flow_directional_polygon_supported=True,
            builtin_person_vehicle_model_id="builtin-person-vehicle-6cls", max_concurrent_models=2,
            builtin_person_vehicle_default_confidence=40, linkage_supported=True, supported_linkages=["recording"],
            applyStatus="runtime_available")


def utc():
    return datetime.now(timezone.utc)


def stamp(t):
    return t.isoformat(timespec="milliseconds").replace("+00:00", "Z")


def packet(index, when=None, camera=CAM, **fields):
    when = when or utc()
    obj = copy.deepcopy(SAMPLES[index])
    obj.update(deviceId=camera, messageId=str(uuid4()), sentAt=stamp(utc()))
    p = obj["payload"]
    p["record_id"] = str(uuid4())
    if index == 0:
        p.update(window_start=stamp(when - timedelta(minutes=1)), window_end=stamp(when))
    else:
        p.update(sampled_at=stamp(when), sensor_id=camera.replace("cam-", "mic-"))
        p.pop("observation_id", None)
    p.update(fields)
    return obj


def levels(when, tick=0):
    data = packet(1, when)
    channels = data["payload"]["channels"]
    channels[1]["status"] = "uncalibrated"
    del channels[1]["laeq_dba"]
    channels[4] = dict(channel=5, status="fault")
    channels[6]["rms_dbfs"] = 0
    for i in [0, 2, 3, 5]:
        ch = channels[i]
        ch["rms_dbfs"] = round(ch["rms_dbfs"] + 2 * sin(tick / 4 + i), 1)
        ch["laeq_dba"] = round(ch["laeq_dba"] + 3 * sin(tick / 5 - i), 1)
    return data


def flow_rule():
    return dict(id="gate-01", name="步行街入口", event_type="passenger_flow", enabled=True,
                model_id=CAPS["builtin_person_vehicle_model_id"],
                parameters=dict(abnormal_audio_input=False, sound_intensity_rises_steeply=False,
                                sound_intensity_drops_sharply=False, sensitivity1=50, sensitivity2=0,
                                sound_intensity_threshold=0, confidence=40, duration_seconds=0, direction="both",
                                counting_mode="directional", flow_shape="line", cooldown_seconds=60,
                                geometry=dict(points=[dict(x=.2, y=.5), dict(x=.8, y=.5)]),
                                class_ids=[0], class_names=["人员"]),
                schedule_time=dict(frequency="每天", anchor_date="2026-12-16",
                                   time_periods=[dict(start="00:00", end="24:00")]),
                linkage_mode=dict(email_linkage=False, upload_center=False, alarm_output=False,
                                  recording=False, storage=False))


class Camera:
    def __init__(self, name=CAM):
        self.name = name
        self.topic = TOPIC.replace(CAM, name)
        self.client = Client(name)
        assert self.client.subscribe(self.topic)
        self.rules, self.revision, self.reads = [flow_rule()], 42, 0
        self.instance = str(uuid4())
        self.last = None
        self.actions = []

    def send(self, obj):
        self.client.send(obj, self.topic)

    def smart(self, message):
        p = message["payload"]
        op = p.get("operate")
        self.actions.append(op)
        code = 200
        if op == "setConfig":
            if p["revision"] != self.revision:
                code = 409
            else:
                self.rules = p["rules"]
                self.revision += 1
        elif op == "getConfig":
            self.reads += 1
        elif op != "getCapabilities":
            raise AssertionError("Unexpected operation " + str(op))
        runtime = dict(id="gate-01", state="armed", trigger_count=0, linkage_status="none",
                       counting_mode="directional", counter_scope="runtime_session",
                       enter_count=50 + 2 * self.reads, leave_count=25 + self.reads, initial_enter_count=0,
                       observation_gaps=0, uncertain_tracks=0)
        data = CAPS if op == "getCapabilities" else dict(revision=self.revision, saved=op == "setConfig" and code == 200,
            applyStatus="runtime_available", capabilities=CAPS, runtime_instance=self.instance,
            rules=self.rules, runtime=[runtime])
        self.send(dict(message, messageId=str(uuid4()), msgDir="dev2platform", sentAt=stamp(utc()),
                       payload=dict(sourceMsgId=message["messageId"], code=code, msg="ok" if code == 200 else "conflict",
                                    errCode=0 if code == 200 else 4091, errDetail="", bizData=data)))
        print(self.name, op, code, "revision", self.revision, flush=True)

    def receive(self, timeout):
        try:
            message = self.client.messages.get(timeout=timeout)
        except queue.Empty:
            return None
        if message.get("msgDir") == "platform2dev":
            if message["subBizType"] == "smartRule":
                self.smart(message)
            else:
                return message
        return None

    def stream(self, tick):
        now = utc()
        if self.name != CAM:
            return
        minute = now.replace(second=0, microsecond=0)
        if minute != self.last:
            flow = packet(0, minute, record_id="demo-" + str(int(minute.timestamp())))
            self.send(flow)
            self.last = minute
        obs = str(uuid4())
        self.send(levels(now, tick))
        self.send(packet(2, now, doa_angle=90, observation_id=obs))
        if tick % 10 == 0:
            self.send(packet(3, now, observation_id=obs))

    def close(self):
        self.client.close()


def run(seconds):
    cameras = []
    try:
        for name in (CAM, SECOND):
            cameras.append(Camera(name))
        start = time.monotonic()
        tick = 0
        print("Ready", flush=True)
        while time.monotonic() < start + seconds:
            if time.monotonic() >= start + tick:
                cameras[0].stream(tick)
                tick += 1
            for camera in cameras:
                reply = camera.receive(.025)
                if reply and reply["payload"].get("code") != 200:
                    raise RuntimeError((reply["subBizType"], reply["payload"].get("code")))
        print("Sent", tick, "frames")
    finally:
        for camera in cameras:
            camera.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--seconds", type=int, default=180)
    run(parser.parse_args().seconds)
