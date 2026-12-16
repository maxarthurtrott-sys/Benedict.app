"""Install into an isolated folder and run the local Benedict service."""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import venv
import zipfile

HERE = Path(__file__).resolve().parent
RUNTIME = HERE / ".runtime"
MODEL = "vosk-model-small-en-us-0.15"
PIPER = "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/northern_english_male/medium/en_GB-northern_english_male-medium."
ASSETS = {
    MODEL + ".zip": ("https://alphacephei.com/vosk/models/" + MODEL + ".zip",
                     "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"),
    "northern.onnx": (PIPER + "onnx", "41199d55776c142c151e018cf77bea80ca5f01b7b834f81cd781df5b751bf2fb"),
    "northern.onnx.json": (PIPER + "onnx.json", "0159d481609238e47e31114496d004b86d7b49d1f95a81adfb6e5ff758d99013"),
}


def prepare_models(folder):
    folder.mkdir(parents=True, exist_ok=True)
    for name, (url, digest) in ASSETS.items():
        dest = folder / name.removesuffix(".zip")
        if dest.exists():
            continue
        print("Downloading", name, flush=True)
        with tempfile.TemporaryDirectory(dir=folder) as temp:
            path = Path(temp) / name
            with urllib.request.urlopen(url, timeout=90) as response, path.open("wb") as file:
                shutil.copyfileobj(response, file)
            if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
                raise RuntimeError(f"Download verification failed for {name}. Try again.")
            if name.endswith(".zip"):
                with zipfile.ZipFile(path) as archive:
                    archive.extractall(temp)
                path = Path(temp) / MODEL
            path.rename(dest)


def main():
    if sys.version_info < (3, 10):
        raise SystemExit("Install 64-bit Python 3.12 and try again.")
    env = RUNTIME / "env"
    python = env / ("Scripts/python.exe" if sys.platform == "win32" else "bin/python")
    if not python.is_file():
        print("Creating Benedict's private Python environment…", flush=True)
        venv.create(env, with_pip=True)
    requirements = HERE / "requirements.txt"
    installed = RUNTIME / "installed.txt"
    if not installed.exists() or installed.read_bytes() != requirements.read_bytes():
        subprocess.check_call([python, "-m", "pip", "install", "-r", requirements])
        shutil.copyfile(requirements, installed)
    if "--connect" in sys.argv:
        subprocess.check_call([python, "-m", "pip", "install", "-r", HERE / "accounts.txt"])
        return subprocess.call([python, HERE / "accounts.py", *sys.argv[2:]])
    prepare_models(RUNTIME)
    return subprocess.call([python, HERE / "server.py", *sys.argv[1:]])


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        pass
