"""Optional chat with a specified Ollama model on the PC or a trusted home network."""
import ipaddress
import json
import re
import requests

from start import RUNTIME

CONFIG = RUNTIME / "ollama.json"
LAN = [ipaddress.ip_network(subnet) for subnet in ("192.168.0.0/16", "10.0.0.0/8", "172.16.0.0/12")]


def target(host, model):
    address = ipaddress.IPv4Address(host)
    if host != "127.0.0.1" and not any(address in net for net in LAN):
        raise ValueError("Use the Pi's private IPv4 address")
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_.:/-]{0,119}", model) or model.endswith("cloud"):
        raise ValueError("Use the name of a downloaded model")
    return {"host": host, "model": model}


def load():
    if not CONFIG.exists():
        return None
    try:
        return target(**json.loads(CONFIG.read_text()))
    except (TypeError, ValueError, OSError):
        return None


def request(device, payload=None):
    url = "http://" + device["host"] + ":11434/api/"
    with requests.Session() as session:
        session.trust_env = False
        response = session.request("POST" if payload else "GET", url + ("chat" if payload else "tags"),
                                   json=payload, allow_redirects=False, timeout=(4, 50 if payload else 5))
        response.raise_for_status()
        return response.json()


def configure(data):
    if not data.get("model"):
        CONFIG.unlink(missing_ok=True)
        return None
    device = target(data["host"], data["model"])
    names = {m["name"] for m in request(device)["models"] if not m.get("remote_host")}
    if not (names & {device["model"], device["model"] + ":latest"}):
        raise ValueError("Model not installed")
    CONFIG.parent.mkdir(parents=True, exist_ok=True)
    CONFIG.write_text(json.dumps(device))
    return device


def chat(device, messages):
    # Text-only. No tools, account data or instructions to execute.
    result = request(device, {
        "model": device["model"], "stream": False, "options": {"num_predict": 140},
        "messages": [{"role": "system", "content": "You are Benedict. Reply in two short, spoken sentences. "
                      "You cannot check live information, access accounts or perform actions."}, *messages]
    })
    return result["message"]["content"][:900]
