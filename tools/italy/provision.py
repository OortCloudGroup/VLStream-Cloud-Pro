"""One-time tenant draft -> publish -> blueprint -> device setup on a fresh loopback Pro lab."""
from pathlib import Path
import json
import os
import requests

ROOT = Path(__file__).resolve().parent
BASE = "http://127.0.0.1:28085/vls/iot"


def request(method, endpoint, body=None):
    token = os.environ["VLS_LAB_SESSION"]
    response = requests.request(method, BASE + endpoint, json=body, timeout=20, headers={
        "Blade-Auth": "bearer " + token, "Authorization": "Bearer " + token, "tenantid": "000000"})
    response.raise_for_status()
    result = response.json()
    if result.get("code") != 200 or result.get("success") is False:
        raise ValueError(endpoint, result.get("code"), str(result.get("msg"))[:100])
    return result.get("data")


def publish(model, name):
    tsl = (ROOT / "models" / (name + ".tsl.json")).read_text(encoding="utf8")
    endpoint = "/products/" + model + "/tsl"
    request("PUT", endpoint, {"tslJson": tsl})
    request("POST", endpoint + "/publish")


def provision():
    if request("GET", "/products") or request("GET", "/devices"):
        raise RuntimeError("Only use on an empty disposable tenant")
    parent = request("POST", "/products", {"name": "步行街统计相机", "nodeType": "GATEWAY",
                     "protocolType": "VLS_MQTT_V2", "traitCodesJson": '["video_stream"]'})["id"]
    publish(parent, "camera")
    child = request("POST", "/products/" + parent + "/sub-models/create",
                    {"name": "七通道声学阵列", "protocolType": "VLS_MQTT_V2"})["subProductId"]
    publish(child, "array")
    for n in ("1", "2"):
        camera, sensor = "cam-demo-0" + n, "mic-demo-0" + n
        request("PUT", "/devices/" + camera + "/bind-model",
                {"productId": parent, "deviceName": "步行街 · " + n, "wvpProtocol": "VLSTREAM",
                 "wvpRowId": "7100" + n, "onlineStatus": "ONLINE"})
        request("POST", "/devices", {"productId": child, "deviceId": sensor,
                "deviceName": "声学阵列 · " + n, "parentGatewayDeviceId": camera})
        for device in (camera, sensor):
            profile = request("GET", "/devices/" + device + "/runtime-profile")
            assert profile["bound"] and profile["observations"] and profile["modelState"] == "PUBLISHED"
    print("Two tenant models published, two camera/array pairs bound and verified")


if __name__ == "__main__":
    provision()
