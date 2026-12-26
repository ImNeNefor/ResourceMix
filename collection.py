"""Copy the visual collection exported by Resource Mix into the six matching release jars.
Run locally with Python 3.10+. No imports or execution of code from the supplied jar.
"""
import argparse, io, json, re, shutil, tempfile, zipfile
from pathlib import Path

VERSIONS = ("1.16.5","1.20.1","1.20.4","1.21.4","1.21.11","26.3")
PREFIX = "resourcemix-shelf/"
INDEX = PREFIX+"catalog.tsv"
ALLOWED = re.compile(r"resourcemix-shelf/(?:catalog\.tsv|\d{1,7}\.(?:data|png(?:\.mcmeta)?))\Z")

def run(release, source, directory):
    with zipfile.ZipFile(release) as kit, zipfile.ZipFile(source) as packed:
        data = [i for i in packed.infolist() if i.filename.startswith(PREFIX) and not i.is_dir()]
        names = {i.filename for i in data}
        if INDEX not in names or len(names)<2 or len(names)!=len(data) or not all(ALLOWED.fullmatch(n) for n in names):
            raise ValueError("Нужен JAR с коллекцией из меню «Мои паки» → «Собрать JAR».")
        if sum(i.file_size for i in data)>1800*(1<<20):
            raise ValueError("Слишком большая библиотека")
        with tempfile.TemporaryDirectory(dir=directory.parent) as tmp:
            for version in VERSIONS:
                name=f"ResourceMix-1.3.1-fabric-{version}.jar"
                path=f"Fabric/{name}"
                if kit.getinfo(path).file_size>8<<20: raise ValueError("Проверьте архив релиза")
                with zipfile.ZipFile(io.BytesIO(kit.read(path))) as original, \
                     zipfile.ZipFile(Path(tmp)/name,"w",zipfile.ZIP_DEFLATED,compresslevel=1) as out:
                    meta=json.loads(original.read("fabric.mod.json"))
                    if meta["id"]!="resourcemix" or meta["version"]!="1.3.1" or meta["depends"]["minecraft"]!=version:
                        raise ValueError("Несовпадение версии")
                    for z,entries in ((original,original.infolist()),(packed,data)):
                        for info in entries:
                            if info.is_dir() or z is original and info.filename.startswith(PREFIX):continue
                            with z.open(info) as inp, out.open(info.filename,"w") as target:
                                shutil.copyfileobj(inp,target,1<<20)
                print(version, "OK")
            directory.mkdir(exist_ok=False)
            for jar in Path(tmp).glob("*.jar"):shutil.move(str(jar),str(directory/jar.name))

if __name__=="__main__":
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument("release",type=Path)
    args.add_argument("source",type=Path)
    args.add_argument("output",type=Path)
    a=args.parse_args();run(a.release,a.source,a.output.resolve())

