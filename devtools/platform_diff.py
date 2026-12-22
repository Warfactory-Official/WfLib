#!/usr/bin/env python3
"""Diffs MC/loader API across version nodes; emits class and member denylists plus census."""
import argparse
import collections
import glob
import os
import re
import subprocess
import sys
import zipfile

LOADER_PACKAGES = [
    ("net.neoforged.bus.api", "net.minecraftforge.eventbus.api"),
    ("net.neoforged.fml", "net.minecraftforge.fml"),
    ("net.neoforged.api.distmarker", "net.minecraftforge.api.distmarker"),
    ("net.neoforged.neoforge", "net.minecraftforge"),
]
IMPORT = re.compile(
    r"^import\s+(static\s+)?((?:net\.minecraft|net\.neoforged|net\.minecraftforge|com\.mojang)[\w.]*?)(\.\*)?;",
    re.M,
)
HEADER = re.compile(r"^(?:public |protected )?(?:\w+ )*(?:class|interface|enum|record) ([\w.$]+)")
JAVAP_CHUNK = 60
EXCLUDED_FROM_FILE_COUNT = "net.minecraft.resources.ResourceLocation"


def swap(name, pairs):
    for src, dst in pairs:
        if name == src or name.startswith(src + "."):
            return dst + name[len(src):]
    return name


def to_forge(name):
    return swap(name, LOADER_PACKAGES)


def to_neo(name):
    return swap(name, [(f, n) for n, f in LOADER_PACKAGES])


class Node:
    def __init__(self, spec, forge):
        self.id, directory = spec.split("=", 1)
        self.forge = forge
        artifacts = os.path.join(directory, "artifacts")
        entries = open(os.path.join(directory, "clientRunClasspath.txt")).read().strip().split(os.pathsep)
        merged = sorted(glob.glob(os.path.join(artifacts, "*-merged.jar")))
        if not merged:
            sys.exit(f"{self.id}: no *-merged.jar in {artifacts}")
        self.jars = [e for e in entries if e.endswith(".jar")] + merged
        self.classes = set()
        for jar in self.jars:
            with zipfile.ZipFile(jar) as z:
                self.classes.update(n[:-6].replace("/", ".") for n in z.namelist() if n.endswith(".class"))
        print(f"{self.id}: {len(self.classes)} classes", file=sys.stderr)

    def resolve(self, name):
        if self.forge:
            name = to_forge(name)
        if name in self.classes:
            return name
        parts = name.split(".")
        for i in range(len(parts) - 1, 2, -1):
            candidate = ".".join(parts[:i]) + "$" + "$".join(parts[i:])
            if candidate in self.classes:
                return candidate
        return None

    def signatures(self, binary_names):
        classpath = os.pathsep.join(self.jars)
        out = {}
        for i in range(0, len(binary_names), JAVAP_CHUNK):
            run = subprocess.run(
                ["javap", "-public", "-cp", classpath] + binary_names[i:i + JAVAP_CHUNK],
                capture_output=True, text=True, check=True,
            )
            current = None
            for line in run.stdout.splitlines():
                head = None if line.startswith(" ") else HEADER.match(line)
                if head:
                    current = out.setdefault(to_neo(head.group(1)) if self.forge else head.group(1), set())
                elif current is not None and line.startswith("  ") and "(" in line:
                    current.add(line.strip().rstrip(";"))
        return out


def scan_sources(sources):
    uses = collections.defaultdict(lambda: collections.defaultdict(set))
    totals = collections.Counter()
    for repo, root in sources:
        for dirpath, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d != "build"]
            for f in files:
                if not f.endswith(".java"):
                    continue
                path = os.path.join(dirpath, f)
                totals[repo] += 1
                text = open(path, errors="ignore").read()
                for m in IMPORT.finditer(text):
                    name = m.group(2)
                    if m.group(1) and not m.group(3):
                        name = name.rsplit(".", 1)[0]
                    elif m.group(3) and not m.group(1):
                        continue
                    uses[name][repo].add(path)
    return uses, totals


def simple_names(sig, renames):
    sig = re.sub(r"\b(?:\w+\.)+(\w+)", r"\1", sig)
    for src, dst in renames:
        sig = sig.replace(src, dst)
    return sig


def member_name(sig, owner):
    m = re.search(r"(\w+)\(", sig)
    if not m:
        return None
    name = m.group(1)
    return "<init>" if name == owner.rsplit(".", 1)[-1].rsplit("$", 1)[-1] else name


def family(name):
    return ".".join(name.split(".")[:4])


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--node", action="append", required=True, metavar="ID=DIR",
                    help="NeoForge node: moddev dir holding clientRunClasspath.txt and artifacts/; first is the reference")
    ap.add_argument("--forge-node", action="append", default=[], metavar="ID=DIR",
                    help="Forge probe node; loader packages normalised to NeoForge spelling")
    ap.add_argument("--source", action="append", required=True, metavar="NAME=DIR",
                    help="repo source root to scan for imports")
    ap.add_argument("--rename", action="append", default=[], metavar="FROM=TO",
                    help="simple-name rename applied to non-reference member signatures (e.g. Identifier=ResourceLocation)")
    ap.add_argument("--out", required=True, help="output directory")
    args = ap.parse_args()

    nodes = [Node(s, False) for s in args.node] + [Node(s, True) for s in args.forge_node]
    ref, others = nodes[0], nodes[1:]
    renames = [tuple(r.split("=", 1)) for r in args.rename]
    uses, totals = scan_sources([tuple(s.split("=", 1)) for s in args.source])

    present = {n.id: {c: n.resolve(c) for c in uses} for n in nodes}
    differing = sorted(c for c in uses if any(present[n.id][c] is None for n in nodes))
    shared = sorted(c for c in uses if c not in set(differing))
    print(f"imported classes: {len(uses)}; on all nodes: {len(shared)}; differing: {len(differing)}")
    for n in nodes:
        print(f"  missing on {n.id}: {sum(1 for c in uses if present[n.id][c] is None)}")
    only = {n.id: sum(1 for c in differing if present[n.id][c] is None and
                      all(present[m.id][c] is not None for m in nodes if m is not n)) for n in nodes}
    print("  sole-gap per node:", only, "; multi-gap:",
          sum(1 for c in differing if sum(present[n.id][c] is None for n in nodes) > 1))

    sigs = {n.id: n.signatures(sorted({present[n.id][c] for c in shared})) for n in nodes}
    member_owners = collections.defaultdict(set)
    for n in others:
        for owner, base in sigs[ref.id].items():
            theirs = sigs[n.id].get(owner)
            if theirs is None:
                continue
            base_n = {simple_names(s, []) for s in base}
            theirs_n = {simple_names(s, renames) for s in theirs}
            member_owners[owner].update(filter(None, (member_name(s, owner) for s in base_n - theirs_n)))
    seed = sorted(f"{o}#{m}" for o, ms in member_owners.items() for m in ms)

    os.makedirs(args.out, exist_ok=True)
    with open(os.path.join(args.out, "platform-denylist.txt"), "w") as f:
        f.writelines(f"{present[ref.id][c] or c}\n" for c in differing)
    with open(os.path.join(args.out, "platform-member-denylist.seed.txt"), "w") as f:
        f.writelines(f"{s}\n" for s in seed)

    diff_set = set(differing) - {EXCLUDED_FROM_FILE_COUNT}
    repo_files = {r: {p for c in diff_set for p in uses[c].get(r, ())} for r in totals}
    census = ["# per repo: files importing a differing class (ResourceLocation excluded) / java files"]
    census += [f"{r}\t{len(repo_files[r])}/{totals[r]}" for r in totals]
    census.append(f"ResourceLocation imports\t{sum(len(v) for v in uses.get(EXCLUDED_FROM_FILE_COUNT, {}).values())}")
    census.append("# per family (package prefix): imported, differing, files importing a differing class")
    fam = collections.defaultdict(lambda: [0, 0, set()])
    for c in uses:
        row = fam[family(c)]
        row[0] += 1
        if c in diff_set:
            row[1] += 1
            row[2].update(p for r in uses[c].values() for p in r)
    for k, (imported, diff, files) in sorted(fam.items(), key=lambda kv: -len(kv[1][2])):
        census.append(f"{k}\t{imported}\t{diff}\t{len(files)}")
    census.append(f"# member seed: {len(seed)} entries over {len(member_owners)} classes")
    with open(os.path.join(args.out, "platform-census.txt"), "w") as f:
        f.writelines(f"{line}\n" for line in census)
    print("\n".join(census[:census.index("# per family (package prefix): imported, differing, files importing a differing class")]))
    print(census[-1])


if __name__ == "__main__":
    main()
