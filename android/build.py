"""Build the Android 8+ app with the official SDK build tools, Java 21 and Python 3."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import urllib.request
import zipfile

HERE = Path(__file__).resolve().parent
SDK = Path(os.environ["ANDROID_HOME"])
TOOLS = Path(os.environ.get("BUILD_TOOLS", SDK / "build-tools/35.0.0"))
ANDROID = SDK / "platforms/android-35/android.jar"
BUILD = HERE / "build"
CACHE = Path(os.environ.get("BENEDICT_CACHE", BUILD / "downloads"))
MVN = "https://repo.maven.apache.org/maven2/"
FILES = {
    "ecj.jar": (MVN + "org/eclipse/jdt/ecj/3.40.0/ecj-3.40.0.jar",
                "05cc22a24e7982970f63a405fc6c820bc80b806f27f3c5a6236fc475f8f7152b"),
    "vosk75.aar": (MVN + "com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar",
                   "ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad"),
    "jna18.aar": (MVN + "net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar",
                  "7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0"),
    "model.zip": ("https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
                  "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"),
}


def run(*command):
    subprocess.run([str(x) for x in command], check=True, cwd=BUILD)


def main():
    key = Path(os.environ["BENEDICT_KEYSTORE"]).resolve()
    if not key.is_file() or not os.environ.get("BENEDICT_KEYPASS"):
        raise SystemExit("Supply an existing private keystore and BENEDICT_KEYPASS.")
    BUILD.mkdir(exist_ok=True)
    CACHE.mkdir(parents=True, exist_ok=True)
    for name, (url, digest) in FILES.items():
        path = CACHE / name
        if not path.exists():
            urllib.request.urlretrieve(url, path)
        if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise SystemExit(f"Unexpected download for {name}. Remove that cached file and retry.")
    for name in ("classes", "gen", "res", "dex"):
        shutil.rmtree(BUILD / name, ignore_errors=True)
        (BUILD / name).mkdir()
    shutil.copytree(HERE / "res", BUILD / "res", dirs_exist_ok=True)
    shutil.copyfile(HERE.parent / "icon512.png", BUILD / "res/drawable/benedict.png")
    run(TOOLS / "aapt2", "compile", "--dir", "res", "-o", "resources.zip")
    run(TOOLS / "aapt2", "link", "-I", ANDROID, "--manifest", HERE / "AndroidManifest.xml",
        "--java", "gen", "-o", "base.apk", "resources.zip")
    abis = os.environ.get("BENEDICT_ABIS", "arm64-v8a armeabi-v7a").split()
    jars = []
    with zipfile.ZipFile(BUILD / "base.apk", "a", compression=zipfile.ZIP_DEFLATED) as apk:
        for lib in ("jna18", "vosk75"):
            with zipfile.ZipFile(CACHE / (lib + ".aar")) as aar:
                jars.append(str(BUILD / (lib + ".jar")))
                Path(jars[-1]).write_bytes(aar.read("classes.jar"))
                for item in aar.namelist():
                    if item.endswith(".so") and item.split("/")[1] in abis:
                        apk.writestr("lib/" + item[4:], aar.read(item))
        apk.write(CACHE / "model.zip", "assets/model.zip", compress_type=zipfile.ZIP_STORED)
        apk.write(HERE / "NOTICE.md", "assets/NOTICE.md")
        apk.write(HERE / "Apache-2.0.txt", "assets/Apache-2.0.txt")
    run("java", "-jar", CACHE / "ecj.jar", "-1.8", "-proc:none", "-encoding", "UTF-8",
        "-classpath", os.pathsep.join([str(ANDROID), *jars]), "-d", "classes", HERE / "src", "gen")
    with zipfile.ZipFile(BUILD / "code.jar", "w") as code:
        for path in (BUILD / "classes").rglob("*.class"):
            code.write(path, path.relative_to(BUILD / "classes"))
    run(TOOLS / "d8", "--min-api", "26", "--lib", ANDROID, "--output", "dex", "code.jar", *jars)
    with zipfile.ZipFile(BUILD / "base.apk", "a", compression=zipfile.ZIP_DEFLATED) as apk:
        for path in (BUILD / "dex").glob("*.dex"):
            apk.write(path, path.name)
    run(TOOLS / "zipalign", "-f", "-P", "16", "4", "base.apk", "aligned.apk")
    run(TOOLS / "apksigner", "sign", "--ks", key, "--ks-pass", "env:BENEDICT_KEYPASS",
        "--out", "Benedict-Voice.apk", "aligned.apk")
    run(TOOLS / "apksigner", "verify", "--verbose", "Benedict-Voice.apk")


if __name__ == "__main__":
    main()
