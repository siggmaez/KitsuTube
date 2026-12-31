"""KitsuTube: build the .apk and the .kpatch from a stock YouTube apk.

    python build.py path/to/youtube-21.35.448.apk

The stock apk gets the few Morphe patches it cannot do without, KitsuTube is layered on top, the result is
signed, and the patch that turns the stock apk into it is written and checked.

Needs Python 3 with bsdiff4, a JDK and the Android SDK (build-tools, one
platform). Everything else is downloaded into tools/ and checked by SHA-256.

KitsuTube is GPL-3.0-or-later; see LICENSE and NOTICE.md.
"""

import argparse
import glob
import gzip
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(ROOT, "tooling"))
import apk as apkfile  # noqa: E402
import kpatch  # noqa: E402

TOOLS = os.path.join(ROOT, "tools")
WORK = os.path.join(ROOT, "work")
DIST = os.path.join(ROOT, "dist")
VERSION = open(os.path.join(ROOT, "VERSION"), encoding="utf-8").read().strip()

BASE_VERSION = "21.35.448"
BASE_SHA256_CERT = "5aad2bee6db95d17e05a08d7d1e64c10a1511879154483916b6ae6c7fd9cb0c6"
MIN_SDK = 31
# As little of Morphe's as will do: signing in through MicroG, video that does not stop,
# the hook that hands the Download button to us, its ad blocking, and the switches our own
# settings turn: what to hide, background playback and the header logo.
PATCHES = ["GmsCore support", "Spoof video streams", "Downloads", "Hide ads",
           "Remove background playback restrictions", "Hide layout components", "Navigation bar",
           "Hide video action buttons", "Change header", "Video quality"]

GH = "https://github.com/"
MAVEN = "https://repo1.maven.org/maven2/"
GOOGLE = "https://dl.google.com/dl/android/maven2/com/android/tools/smali/"
DOWNLOADS = {
    "morphe-cli.jar": (GH + "MorpheApp/morphe-cli/releases/download/v2.7.0/morphe-desktop-2.7.0-all.jar",
                       "7d6a28a58bd772f80646f6c4aa3bf5fae7836ded0702705750a5bd5d6144b583"),
    "patches.mpp": (GH + "MorpheApp/morphe-patches/releases/download/v2.5.0/patches-2.5.0.mpp",
                    "e9add83341dca919f32dc565a52aadbec3abd55cea47745bdc0f7e84a49a0412"),
    "microg.apk": (GH + "MorpheApp/MicroG-RE/releases/download/7.6.1/microg-7.6.1-icon-arm64-v8a.apk",
                   "eb92ceef0ce29d448e85bbb05fdf2e92a3a1aa4dbedde00ce809fb85b0349137"),
    "dexlib2.jar": (GOOGLE + "smali-dexlib2/3.0.9/smali-dexlib2-3.0.9.jar",
                    "8b547506f62f91d74b70f4beb4989b99e1ff61fc50b2525e9796ca35f0a351dc"),
    "smali-util.jar": (GOOGLE + "smali-util/3.0.9/smali-util-3.0.9.jar",
                       "4673762894ba4156081fc5c642f74d6e78aef8b1a9c7702d691e3171d8cc1153"),
    "guava.jar": (MAVEN + "com/google/guava/guava/31.1-android/guava-31.1-android.jar",
                  "32ac2ed709d96d278b5d2e3e5cea178fa4939939c525fb647532f013308db309"),
    "failureaccess.jar": (MAVEN + "com/google/guava/failureaccess/1.0.1/failureaccess-1.0.1.jar",
                          "a171ee4c734dd2da837e4b16be9df4661afab72a41adaf31eb84dfdaf936ca26"),
    "extractor.jar": ("https://jitpack.io/com/github/TeamNewPipe/NewPipeExtractor/v0.27.1/"
                      "NewPipeExtractor-v0.27.1.jar", None),
    "nanojson.jar": ("https://jitpack.io/com/github/TeamNewPipe/nanojson/"
                     "e9d656ddb49a412a5a0a5d5ef20ca7ef09549996/"
                     "nanojson-e9d656ddb49a412a5a0a5d5ef20ca7ef09549996.jar",
                     "d495881a322b3c72e5d43284afd7d7021520028ca8b7c6ba861e3fd8d90614d5"),
    "jsoup.jar": (MAVEN + "org/jsoup/jsoup/1.24.1/jsoup-1.24.1.jar",
                  "fabbb4aaf7fb5340aed0613826ecd110427999d765d8e0367cedde2950d7097c"),
    "rhino.jar": (MAVEN + "org/mozilla/rhino/1.8.1/rhino-1.8.1.jar",
                  "98a06d42bdd69da15bf9c2a7812b4cfe648ca9e64fe8baaeb502a32b0ed2c8ac"),
    "protobuf.jar": (MAVEN + "com/google/protobuf/protobuf-javalite/4.36.2/protobuf-javalite-4.36.2.jar",
                     "8f4f93d08cb37130ecb0bc69d376d7d27c36ff04ddb1bb27430b06caa9fa062e"),
    "jzlib.jar": (MAVEN + "com/jcraft/jzlib/1.1.3/jzlib-1.1.3.jar",
                  "89b1360f407381bf61fde411019d8cbd009ebb10cff715f3669017a031027560"),
    # the emoji fonts offered in the settings; "git:" is the file's id in its repository
    "emoji-noto.ttf": ("https://raw.githubusercontent.com/googlefonts/noto-emoji/v2.047/fonts/NotoColorEmoji.ttf",
                       "git:d71fc7ac3febadb6256123e8fb7c474a38e997bd"),
    "emoji-mono.ttf": ("https://raw.githubusercontent.com/google/fonts/d50d12f162efc7bde4ce60f64b03949c56c9f317/"
                       "ofl/notoemoji/NotoEmoji%5Bwght%5D.ttf", "git:c2c26ab612a88a8610ff9cfbb89299bf2aea6c7a"),
    "emoji-twemoji.ttf": (GH + "mozilla/twemoji-colr/releases/download/v0.7.0/Twemoji.Mozilla.ttf", None),
    # the speech models of voice input (tinyasr, Apache-2.0): English, Russian and Ukrainian in one, Kazakh
    # (with Kyrgyz) in another; and Silero VAD (MIT)
    "asr-kk.tzf.gz": ("https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/"
                      "models/kk-ky.tzf.gz", "git:2c7ee4f5d434a94861f4b47bc2fa406a59605ee1"),
    "asr.tzf.gz": ("https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/"
                   "models/en-ru-uk.tzf.gz", "git:b3c9fc7d8f0270eaeae847dfb85d43e81450308f"),
    "vad.onnx.gz": ("https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/"
                    "models/silero_vad.onnx.gz", "git:a7c248644718ed29544de783889463a292995045"),
    "arsclib.jar": (MAVEN + "io/github/reandroid/ARSCLib/1.4.0/ARSCLib-1.4.0.jar",
                    "0cc95b160ba4c731a5cadb455f32b79f4e64b4160bc5ec3e5183ea3676b385ce"),
}
EXTRACTOR_LIBS = ["extractor.jar", "nanojson.jar", "jsoup.jar", "rhino.jar", "protobuf.jar"]

# The M3 Expressive shape scale over YouTube's own corner tokens, in dp.
SHAPES = {"min": 4, "condensed": 8, "compact": 12, "cozy": 16, "comfortable": 20,
          "expanded": 28, "prominent": 28, "hero": 32, "huge": 48}
EXTRA_SHAPES = {"google_dialog_corner_radius": 28, "gm3_dialog_corner_size": 28,
                "google_card_corner_radius": 20, "lockup_compact_thumbnail_corner_radius": 16}
# YouTube's palette tokens -> the wallpaper palette (android.R.color ids).
ACCENT1 = {50: 0x01060039, 200: 0x0106003B, 600: 0x0106003F, 800: 0x01060041}
NEUTRAL1 = {50: 0x0106001F, 100: 0x01060020, 700: 0x01060026, 800: 0x01060027, 900: 0x01060028}
NEUTRAL2 = {200: 0x0106002E, 600: 0x01060032, 700: 0x01060033}
COLOURS = {
    "default_grey1": NEUTRAL1[900], "default_grey5": NEUTRAL1[900], "default_grey10": NEUTRAL1[900],
    "default_grey20": NEUTRAL1[800], "default_grey25": NEUTRAL1[800], "default_grey30": NEUTRAL1[700],
    "default_grey40": NEUTRAL2[700], "default_grey50": NEUTRAL2[600], "default_grey80": NEUTRAL2[200],
    "default_grey90": NEUTRAL1[100], "default_grey95": NEUTRAL1[50], "default_grey99": NEUTRAL1[50],
    "baseline_blue_dark_blue": ACCENT1[600], "baseline_blue_light_blue": ACCENT1[200],
    "baseline_blue_pale_blue": ACCENT1[50], "baseline_blue_navy_blue": ACCENT1[800],
}


def say(text):
    print(text, flush=True)


def run(*args, **kwargs):
    done = subprocess.run(args, capture_output=True, text=True, errors="replace", **kwargs)
    if done.returncode:
        sys.exit("%s\n%s%s" % (" ".join(args), done.stdout[-4000:], done.stderr[-4000:]))
    return done.stdout


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def tool(name):
    path = os.path.join(TOOLS, name)
    url, wanted = DOWNLOADS[name]
    if not os.path.exists(path):
        say("downloading " + url)
        os.makedirs(TOOLS, exist_ok=True)
        urllib.request.urlretrieve(url, path + ".part")
        os.replace(path + ".part", path)
    if wanted and wanted.startswith("git:"):
        with open(path, "rb") as handle:
            data = handle.read()
        if hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest() != wanted[4:]:
            sys.exit("%s is not the expected file; delete it and try again" % path)
    elif wanted and sha256(path) != wanted:
        sys.exit("%s does not have the expected SHA-256; delete it and try again" % path)
    return path


class Sdk:
    def __init__(self):
        for home in (os.environ.get("ANDROID_HOME"),
                     os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk")):
            if home and os.path.isdir(home):
                break
        else:
            sys.exit("Android SDK not found; set ANDROID_HOME")

        def newest(pattern):
            found = sorted(glob.glob(pattern), key=lambda p: [int(n) for n in re.findall(r"\d+", p)])
            if not found:
                sys.exit("missing: " + pattern)
            return found[-1]

        tools = newest(os.path.join(home, "build-tools", "*"))
        windows = os.name == "nt"
        self.aapt2 = os.path.join(tools, "aapt2.exe" if windows else "aapt2")
        self.zipalign = os.path.join(tools, "zipalign.exe" if windows else "zipalign")
        # the jars themselves: the .bat wrappers split paths that hold brackets or commas
        self.d8 = ("java", "-Xmx2g", "-cp", os.path.join(tools, "lib", "d8.jar"), "com.android.tools.r8.D8")
        self.apksigner = ("java", "-jar", os.path.join(tools, "lib", "apksigner.jar"))
        self.android_jar = newest(os.path.join(home, "platforms", "android-*", "android.jar"))


def deflate_many(blobs):
    """Deflate with JZlib 1.1.3, the compressor whatever applies a .kpatch uses too."""
    if not blobs:
        return []
    jzlib = tool("jzlib.jar")
    os.makedirs(WORK, exist_ok=True)
    helper = os.path.join(WORK, "deflate")
    if not os.path.exists(os.path.join(helper, "Deflate.class")):
        os.makedirs(helper, exist_ok=True)
        run("javac", "-nowarn", "-cp", jzlib, "-d", helper,
            os.path.join(ROOT, "tooling", "Deflate.java"))
    with tempfile.TemporaryDirectory(prefix="kitsutube-") as room:
        for at, blob in enumerate(blobs):
            with open(os.path.join(room, "%d.in" % at), "wb") as handle:
                handle.write(blob)
        run("java", "-Xmx2g", "-cp", helper + os.pathsep + jzlib, "Deflate", room)
        out = []
        for at in range(len(blobs)):
            with open(os.path.join(room, "%d.out" % at), "rb") as handle:
                out.append(handle.read())
        return out


def morphe(stock):
    """The stock apk with PATCHES: what a re-signed YouTube needs to work at all."""
    out = os.path.join(WORK, "morphe.apk")
    stamp = out + ".sha256"
    header = os.path.join(ROOT, "art", "header")
    drawn = "".join(sha256(path) for path in sorted(glob.glob(os.path.join(header, "*", "*.png"))))
    wanted = sha256(stock) + DOWNLOADS["patches.mpp"][1] + ",".join(PATCHES) + drawn
    if os.path.exists(out) and os.path.exists(stamp) and open(stamp).read() == wanted:
        say("morphe: reusing " + out)
        return out
    result = os.path.join(WORK, "morphe.json")
    say("morphe: patching (a few minutes)")
    run("java", "-jar", tool("morphe-cli.jar"), "patch", "-p", tool("patches.mpp"),
        "--exclusive", *[part for name in PATCHES
                         for part in (("-e", name, "-Ocustom=" + header) if name == "Change header"
                                      else ("-e", name))],
        "--unsigned", "-t", os.path.join(WORK, "morphe-tmp"), "-r", result, "-o", out, stock)
    report = json.load(open(result, encoding="utf-8"))
    if not report["success"] or report["failedPatches"]:
        sys.exit("morphe failed: %s" % report["failedPatches"])
    say("morphe: %d patches applied" % len(report["appliedPatches"]))
    with open(stamp, "w") as handle:
        handle.write(wanted)
    return out


# ---------------------------------------------------------------------- code

def classes_of(folder):
    return glob.glob(os.path.join(folder, "**", "*.class"), recursive=True)


def javac(sources, out, classpath):
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    run("javac", "-nowarn", "-encoding", "utf-8", "--release", "11",
        "-classpath", os.pathsep.join(classpath), "-d", out, *sources)


def sources(folder):
    return glob.glob(os.path.join(ROOT, folder, "**", "*.java"), recursive=True)


def mod_dex(sdk):
    classes = os.path.join(WORK, "mod-classes")
    javac(sources("mod"), classes, [sdk.android_jar])
    out = os.path.join(WORK, "mod-dex")
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    run(*sdk.d8, "--release", "--min-api", str(MIN_SDK), "--lib", sdk.android_jar,
        "--output", out, *classes_of(classes))
    with open(os.path.join(out, "classes.dex"), "rb") as handle:
        return handle.read()


def extractor_jar(sdk):
    """NewPipeExtractor and what it needs, as a jar of dex loaded apart from YouTube's classes."""
    libs = [tool(name) for name in EXTRACTOR_LIBS]
    classes = os.path.join(WORK, "extract-classes")
    javac(sources("extractor"), classes, [sdk.android_jar] + libs)
    own = os.path.join(WORK, "extract.jar")
    with zipfile.ZipFile(own, "w") as jar:
        for path in classes_of(classes):
            jar.write(path, os.path.relpath(path, classes).replace(os.sep, "/"))
    dexed = os.path.join(WORK, "extract-dex.jar")
    run(*sdk.d8, "--release", "--min-api", str(MIN_SDK), "--lib", sdk.android_jar,
        "--output", dexed, own, *libs)
    # keep the libraries' own resource files (messages, service lists) beside the dex
    with zipfile.ZipFile(dexed, "a", zipfile.ZIP_DEFLATED) as out:
        have = set(out.namelist())
        for lib in libs:
            with zipfile.ZipFile(lib) as jar:
                for name in jar.namelist():
                    if name.endswith((".class", "/", ".proto", "MANIFEST.MF")) or name in have:
                        continue
                    have.add(name)
                    out.writestr(name, jar.read(name))
    with open(dexed, "rb") as handle:
        return handle.read()


# ------------------------------------------------------------------ assembly

HOOK_LIBS = ["dexlib2.jar", "smali-util.jar", "guava.jar", "failureaccess.jar"]


def hooks(base_path):
    """KitsuTube's own changes to the patched code (tooling/Hook.java): the dex files that differ."""
    out = os.path.join(WORK, "hooks")
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    libs = os.pathsep.join(tool(name) for name in HOOK_LIBS)
    say(run("java", "-Xmx6g", "-cp", libs, os.path.join(ROOT, "tooling", "Hook.java"), base_path, out).strip())
    changed = {}
    for name in os.listdir(out):
        with open(os.path.join(out, name), "rb") as handle:
            changed[name] = handle.read()
    # kept beside the sources but not in the repository: a build without them falls back
    for name in ("game_font.ttf", "game_edit.m4a", "game_edit.txt"):
        extra = os.path.join(ROOT, "art", name)
        if os.path.exists(extra):
            with open(extra, "rb") as handle:
                changed["assets/kitsutube/" + name] = handle.read()
    icons = os.path.join(ROOT, "art", "icons")
    for name in os.listdir(icons):
        with open(os.path.join(icons, name), "rb") as handle:
            changed["res/kitsutube/" + name] = handle.read()
    return changed


def resource_files(aapt2, path):
    """xml resource name -> the file it is stored as."""
    files, current = {}, None
    for line in run(aapt2, "dump", "resources", path).splitlines():
        found = re.match(r"\s+resource 0x[0-9a-f]+ (\S+)", line)
        if found:
            current = found[1]
            continue
        file = re.search(r"\(file\) (\S+)", line)
        if file and current and current.startswith("xml/"):
            files[current[4:]] = file[1]
    return files


def native_libs():
    """ByeDPI's two libraries, built by native/build.sh (on GitHub Actions); name in the apk -> bytes."""
    out = {}
    for abi in ("arm64-v8a", "armeabi-v7a"):
        for name in ("libbyedpi.so", "libhev-socks5-tunnel.so") + (("libkitsuasr.so",) if abi == "arm64-v8a" else ()):
            path = os.path.join(ROOT, "native", "out", abi, name)
            if os.path.exists(path):
                with open(path, "rb") as handle:
                    out["lib/%s/%s" % (abi, name)] = handle.read()
    if len(out) != 5:
        if os.environ.get("KITSUTUBE_NEED_NATIVE"):
            sys.exit("the native libraries are missing: run native/build.sh")
        say("warning: no native libraries, ByeDPI and voice input will say they are not supported")
    return out


def layer(sdk, base_path):
    """Everything KitsuTube puts over the patched apk: name -> bytes."""
    values = os.path.join(WORK, "values.txt")
    with open(values, "w") as handle:
        for name, size in list(("yt_sys_measurement_radius_" + k, v) for k, v in SHAPES.items()) \
                + list(EXTRA_SHAPES.items()):
            handle.write("dimen %s dp %d\n" % (name, size))
        for name, colour in COLOURS.items():
            handle.write("color yt_ref_color_constants_%s ref %d\n" % (name, colour))
    files = resource_files(sdk.aapt2, base_path)
    screens = [files[n] for n in ("settings_fragment", "settings_fragment_cairo") if n in files]
    out = os.path.join(WORK, "layer")
    shutil.rmtree(out, ignore_errors=True)
    say(run("java", "-Xmx3g", "-cp", tool("arsclib.jar"), os.path.join(ROOT, "tooling", "Layer.java"),
            base_path, out, values, *screens).strip())

    changed = {}
    for folder, _, names in os.walk(out):
        for name in names:
            path = os.path.join(folder, name)
            with open(path, "rb") as handle:
                changed[os.path.relpath(path, out).replace(os.sep, "/")] = handle.read()
    with zipfile.ZipFile(base_path) as base:
        dex = [n for n in base.namelist() if re.fullmatch(r"classes\d*\.dex", n)]
    number = 1 + max(int(n[7:-4] or 1) for n in dex)
    changed.update(hooks(base_path))
    changed.update(native_libs())
    changed["classes%d.dex" % number] = mod_dex(sdk)
    changed["assets/kitsutube/extractor.jar"] = extractor_jar(sdk)
    for name in ("asr.tzf", "asr-kk.tzf", "vad.onnx"):
        with gzip.open(tool(name + ".gz"), "rb") as handle:
            changed["assets/kitsutube/asr/" + name] = handle.read()
    say("twemoji sha256 " + sha256(tool("emoji-twemoji.ttf")))
    for name, source in (("assets/kitsutube/microg.apk", tool("microg.apk")),
                         ("assets/kitsutube/emoji/noto.ttf", tool("emoji-noto.ttf")),
                         ("assets/kitsutube/emoji/twemoji.ttf", tool("emoji-twemoji.ttf")),
                         ("assets/kitsutube/emoji/mono.ttf", tool("emoji-mono.ttf")),
                         ("assets/kitsutube/ai_settings.json", os.path.join(ROOT, "assistant", "settings.json")),
                         ("res/kitsutube/foreground.png", os.path.join(ROOT, "art", "foreground.png")),
                         ("res/kitsutube/background.png", os.path.join(ROOT, "art", "background.png")),
                                                  ("assets/kitsutube/badge_helper.png", os.path.join(ROOT, "art", "badge_helper.png")),
                         ("assets/kitsutube/badge_player.png", os.path.join(ROOT, "art", "badge_player.png")),
                         ("assets/kitsutube/game_boss.png", os.path.join(ROOT, "art", "game_boss.png")),
                         ("assets/kitsutube/badge_creator.png", os.path.join(ROOT, "art", "badge_creator.png")),
                         ("assets/kitsutube/badge_friend.png", os.path.join(ROOT, "art", "badge_friend.png")),
                         ("assets/kitsutube/badge_supporter.png", os.path.join(ROOT, "art", "badge_supporter.png")),
                         ("assets/kitsutube/badge_tester.png", os.path.join(ROOT, "art", "badge_tester.png"))):
        with open(source, "rb") as handle:
            changed[name] = handle.read()
    return changed


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("apk", help="stock YouTube %s, one universal apk" % BASE_VERSION)
    parser.add_argument("--keystore", default=os.path.join(os.path.expanduser("~"), ".android", "debug.keystore"))
    parser.add_argument("--alias", default="androiddebugkey")
    parser.add_argument("--password", default=os.environ.get("KITSUTUBE_KEYSTORE_PASSWORD", "android"))
    args = parser.parse_args()
    if not os.path.exists(args.keystore):
        sys.exit("no keystore at " + args.keystore)

    sdk = Sdk()
    os.makedirs(WORK, exist_ok=True)
    os.makedirs(DIST, exist_ok=True)
    certs = run(*sdk.apksigner, "verify", "--print-certs", args.apk)
    if BASE_SHA256_CERT not in certs:
        sys.exit("this apk is not signed by Google")
    badging = run(sdk.aapt2, "dump", "badging", args.apk)
    if "versionName='%s'" % BASE_VERSION not in badging:
        sys.exit("this build is made for YouTube %s" % BASE_VERSION)

    patched = morphe(args.apk)
    changed = layer(sdk, patched)
    unaligned = os.path.join(WORK, "unaligned.apk")
    say("assemble: %d files differ from the stock apk"
        % apkfile.assemble(args.apk, patched, changed, unaligned, deflate_many))

    name = "KitsuTube-%s-yt%s" % (VERSION, BASE_VERSION)
    apk = os.path.join(DIST, name + ".apk")
    run(sdk.zipalign, "-f", "-P", "16", "4", unaligned, apk)
    os.remove(unaligned)
    run(*sdk.apksigner, "sign", "--ks", args.keystore, "--ks-key-alias", args.alias,
        "--ks-pass", "env:KS", "--v1-signing-enabled", "false", "--v4-signing-enabled", "false",
        "--alignment-preserved", "true", apk, env=dict(os.environ, KS=args.password))
    say("built " + apk)

    patch = os.path.join(DIST, name + ".kpatch")
    about = kpatch.make(args.apk, apk, patch, deflate_many)
    check = os.path.join(WORK, "check.apk")
    kpatch.apply(args.apk, patch, check, deflate_many)
    os.remove(check)
    say("kpatch: %.1f MB, applies byte for byte" % (about["patch"]["size"] / 1e6))
    release = {
        "version": VERSION,
        "base_name": "YouTube " + BASE_VERSION,
        "base_sha256": about["base"]["sha256"], "base_size": about["base"]["size"],
        "patch_sha256": about["patch"]["sha256"], "patch_size": about["patch"]["size"],
        "result_size": about["result"]["size"], "apk_sha256": about["result"]["sha256"],
        "updates": [],
    }
    with open(os.path.join(DIST, "KitsuTube.json"), "w", encoding="utf-8") as handle:
        json.dump(release, handle, indent=1)
    say("wrote " + patch)


if __name__ == "__main__":
    main()
