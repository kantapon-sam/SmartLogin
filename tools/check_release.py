"""Validate the Git index and optional release JAR. Only report file names, never matched values."""
import re
import subprocess
import sys
import zipfile
from pathlib import PurePosixPath

allowed = re.compile(
    r"(?:\.gitignore|README\.md|pom\.xml|\.github/workflows/release\.yml|tools/check_release\.py"
    r"|src/(?:main|test)/java/smartlogin/\w+\.java|src/main/resources/smartlogin/login-[a-z]+\.js)"
)
private = re.compile(
    rb"(?i)(?:https?://[^/\s:@]+:[^/\s@]+@|(?:^|\s)[a-z]:[\\/]Users[\\/]"
    rb"|(?:^|[^0-9.])(?:10|192\.168|172\.(?:1[6-9]|2\d|3[01]))(?:\.\d{1,3}){2,3}(?![0-9.])"
    rb"|-----BEGIN (?:RSA |OPENSSH |EC )?PRIVATE KEY-----|gh[pousr]_[a-z0-9]{20,}|github_pat_[a-z0-9_]{20,}"
    rb"|(?m:^\s*(?:user(?:name)?|pass(?:word)?|token|secret)\s*[,=:]\s*[a-z0-9_.@!*-]{3,}\s*$))"
)


def git(*args):
    return subprocess.check_output(["git", *args])


def check(name, data):
    if private.search(data):
        raise SystemExit("Review possible private content in " + name)


files = git("ls-files", "--cached", "-z").decode().strip("\0").split("\0")
for file in files:
    if not allowed.fullmatch(file):
        raise SystemExit("Unexpected Git file: " + file)
    if git("ls-files", "-s", "--", file).startswith(b"120000"):
        raise SystemExit("No symbolic links allowed: " + file)
    data = git("show", ":" + file)
    data.decode("utf-8")
    if file != "tools/check_release.py":
        check(file, data)
print("Checked", len(files), "tracked files")

if len(sys.argv) == 2:
    with zipfile.ZipFile(sys.argv[1]) as jar:
        for file in jar.namelist():
            path = PurePosixPath(file)
            if path.name.lower() in {"login.txt", "credentials.properties", "sites.dat", "athena.dat",
                                     "presets.dat", "position.txt", ".env", "credentials.dat"} or (
                    path.name.startswith("cert-") and path.suffix == ".dat"):
                raise SystemExit("Unexpected private file in jar: " + file)
            if file.startswith("smartlogin/") and not file.endswith("/"):
                if not re.fullmatch(r"smartlogin/(?:[\w$]+\.class|login-[a-z]+\.js)", file):
                    raise SystemExit("Unexpected application resource: " + file)
                check(file, jar.read(file))
        manifest = jar.read("META-INF/MANIFEST.MF")
        check("manifest", manifest)
        if b"Built-By:" in manifest or b"Main-Class: smartlogin.SmartLogin" not in manifest:
            raise SystemExit("Unexpected manifest")
        if jar.read("smartlogin/SmartLogin.class")[6:8] != b"\x00\x34":
            raise SystemExit("Expected Java 8 bytecode")
    print("Checked SmartLogin.jar")
