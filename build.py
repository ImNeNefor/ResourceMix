"""Reproducible client-only build. Run with Python 3.10+ and a JDK matching the target or newer."""
import concurrent.futures, hashlib, json, os, shutil, subprocess, sys, time, urllib.request, zipfile
from pathlib import Path
from os.path import pathsep

project = Path(__file__).resolve().parent
versions = ["1.16.5","1.20.1","1.20.4","1.21.4","1.21.11","26.3"]
version = next((s for s in sys.argv[1:] if not s.startswith("--")), "1.21.11")
if version not in versions:
    sys.exit("Use python build.py ["+" | ".join(versions)+"] [--test]")
current = version=="1.21.11"
modern = version=="26.3"
release = "25" if modern else "21" if version.startswith("1.21.") else "17"
cache = project / ".build" / ("" if current else version)
cache.mkdir(exist_ok=True,parents=True)
os.chdir(cache)
port = project/"versions"/version
dependencies = json.loads(((project / "dependencies.json") if current else port/"deps.json").read_text())
java = Path(os.environ["JAVA_HOME"]) / "bin" / "java" if "JAVA_HOME" in os.environ else "java"
jar_name = f"ResourceMix-1.3.1-fabric-{version}.jar"

def fetch(pair):
    name, spec = pair
    target = Path(name)
    target.parent.mkdir(exist_ok=True, parents=True)
    valid = lambda path: path.exists() and hashlib.sha256(path.read_bytes()).hexdigest() == spec["sha256"]
    if valid(target):
        return
    temp = target.with_suffix(".part")
    for attempt in range(3):
        try:
            print("Downloading", name, flush=True)
            with urllib.request.urlopen(spec["url"], timeout=100) as stream, temp.open("wb") as file:
                shutil.copyfileobj(stream, file)
            if not valid(temp):
                raise ValueError(f"Checksum mismatch for {name}")
            temp.replace(target)
            return
        except Exception:
            temp.unlink(missing_ok=True)
            if attempt == 2:
                raise
            time.sleep(2)

def run(*args):
    subprocess.run([java, *map(str, args)], check=True)

def remap(source, dest, tiny, old, new, *cp):
    Path(dest).unlink(missing_ok=True)
    run("-XX:ActiveProcessorCount=4","-Xmx2g", "-jar", "tiny-remapper-0.12.2-fat.jar", source, dest, tiny, old, new, *cp)

def compile_sources(paths, cp, dest):
    shutil.rmtree(dest, ignore_errors=True)
    Path(dest).mkdir()
    run("-m","jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8", "--release", release, "-proc:none",
        "-cp", pathsep.join(cp), "-d", dest, *paths)

run("-version")
with concurrent.futures.ThreadPoolExecutor(6) as pool:
    list(pool.map(fetch, dependencies.items()))
libs = [n for n in dependencies if n.startswith("libs/")]
loader = [n for n in dependencies if n.startswith("loader/")]
if not modern:
    for archive, tiny in [("intermediary-1.21.11-v2.jar" if current else "intmap.jar", "int.tiny"),("yarn.jar","yarn.tiny")]:
        with zipfile.ZipFile(archive) as z:
            Path(tiny).write_bytes(z.read("mappings/mappings.tiny"))
    if not Path("maps-ok").exists() or not all(Path(p).is_file() for p in ["int.jar","named.jar"]):
        Path("maps-ok").unlink(missing_ok=True)
        remap("client.jar","int.jar","int.tiny","official","intermediary",*libs)
        remap("int.jar","named.jar","yarn.tiny","intermediary","named",*libs)
        Path("maps-ok").touch()
api = []
Path("api").mkdir(exist_ok=True)
Path("fapi").mkdir(exist_ok=True)
with zipfile.ZipFile("api.jar") as z:
    for name in z.namelist():
        file = Path(name).name
        if not name.startswith("META-INF/jars/") or not file.startswith(("fabric-api-base-","fabric-key-binding-api-v1-","fabric-key-mapping-api-v1-","fabric-lifecycle-events-v1-","fabric-screen-api-v1-")):
            continue
        Path("api",file).write_bytes(z.read(name))
        dest = "fapi/"+file
        if modern: shutil.copyfile("api/"+file,dest)
        elif not Path(dest).exists(): remap("api/"+file,dest,"yarn.tiny","intermediary","named","int.jar")
        api.append(dest)
assert len(api)==4
classpath=["client.jar" if modern else "named.jar",*api,*libs,*loader]
if "--deps" in sys.argv:
    sys.exit(0)
src = project/"src/main/java/studio/resourcemix"
sources = sorted(src.glob("*.java"))
if not current:
    sources.remove(src/"ResourceMix.java")
    sources.append(port/"ResourceMix.java")
shutil.rmtree("resources", ignore_errors=True)
shutil.copytree(project/"src/main/resources", "resources")
# Generate the built-in themes in the build cache, using the original pixel-art source.
if not Path("resources/samples").exists():
    generated = Path("src/main/resources")
    (generated / "assets/resourcemix").mkdir(parents=True, exist_ok=True)
    shutil.rmtree(generated / "samples", ignore_errors=True)
    run("-Djava.awt.headless=true", project / "src/test/java/studio/resourcemix/MakeThemes.java")
    shutil.copytree(generated / "samples", "resources/samples")
manifest=Path("resources/fabric.mod.json")
meta=json.loads(manifest.read_text(encoding="utf8"))
deps=meta["depends"]
deps.update(minecraft=version,java=">="+release)
if modern: deps["fabricloader"]=">=0.19.5"
if version=="1.16.5": deps["fabric"]=deps.pop("fabric-api")
if current or version=="1.21.4": sources.append(src/"mixin/SoftBlur.java")
else:
    meta.pop("mixins")
    Path("resources/resourcemix.mixins.json").unlink()
manifest.write_text(json.dumps(meta,ensure_ascii=False,indent=2),encoding="utf8")
Path("resources/target.txt").write_text(version)
compile_sources(sources, classpath, "classes")
run("-m","jdk.jartool/sun.tools.jar.Main", "--create", "--file", "studio-named.jar",
    "-C", "classes", ".", "-C", "resources", ".")
if modern: shutil.copyfile("studio-named.jar",jar_name)
else: remap("studio-named.jar",jar_name,"yarn.tiny","named","intermediary",*classpath)
if "--test" in sys.argv:
    cp = [jar_name, *libs]
    compile_sources([project/"src/test/java/studio/resourcemix/SelfTest.java"], cp, "tests")
    run("-Djava.awt.headless=true","-Xmx640m","-cp",pathsep.join(["tests",*cp]), "studio.resourcemix.SelfTest", "1000")
(project/"build").mkdir(exist_ok=True)
shutil.copyfile(jar_name,project/"build"/jar_name)
print("Ready:", project/"build"/jar_name)
