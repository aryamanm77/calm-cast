"""Build the offline collocation assets from the everyday English TSV, or verify with --check."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
base = root / "app/src/main/assets/collocation"
source = base / "v1.tsv"
verbs = "MAKE DO TAKE HAVE GIVE GET PUT SET GO COME".split()
expected = [f"{v.lower()}-{i:03}" for v in verbs for i in range(1, 101)]


def read_source():
    rows = []
    verb = category = ""
    for line_no, line in enumerate(source.read_text(encoding="utf8").splitlines(), 1):
        if line.startswith("## "):
            verb, category = line[3:], ""
        elif line.startswith("### "):
            category = line[4:]
        elif not line or line.startswith("# ") or line == "ID, phrase, statement (tab separated)":
            continue
        else:
            fields = line.split("\t")
            if len(fields) != 3:
                raise ValueError(f"Expected ID, phrase and statement at line {line_no}")
            uid, phrase, example = fields
            if verb not in verbs or not uid.startswith(verb.lower() + "-") or not category.startswith(verb + " ") or " + " not in category:
                raise ValueError(f"Misplaced entry at line {line_no}")
            if not phrase.strip() or "?" in phrase + example or not example.endswith(".") or not 1 <= len(example.split()) <= 8:
                raise ValueError(f"Invalid phrase or statement for {uid}")
            rows.append(dict(id=uid, verb=verb, category=category, phrase=phrase, example=example,
                             sourceOrder=len(rows) + 1, version=1))
    if [row["id"] for row in rows] != expected:
        raise ValueError("Expected 100 unique, ordered IDs per verb")
    for field in ("phrase", "example"):
        if len({row[field] for row in rows}) != len(rows):
            raise ValueError(f"Duplicate {field}")
    return rows


def write_assets(check):
    rows = read_source()
    outputs = {
        base / "v1.json": json.dumps(rows, ensure_ascii=False, separators=(",", ":")) + "\n",
    }
    groups = Counter((r["verb"], r["category"]) for r in rows)
    audit = ["# Collocation import audit", "",
             f"{len(rows):,} distinct IDs · {len(groups)} categories · 100 per verb · 1,000 phrases and statements",
             "", "Each statement has at most eight words. Each phrase and statement is unique.",
             "", f"v1.tsv SHA-256 `{hashlib.sha256(source.read_bytes()).hexdigest()}`"]
    for path, content in outputs.items():
        audit.extend(["", f"{path.name} SHA-256 `{hashlib.sha256(content.encode()).hexdigest()}`"])
    for verb in verbs:
        audit.extend(["", f"## {verb} · 100", ""])
        audit.extend(f"- {c} · {n}" for (v, c), n in groups.items() if v == verb)
    outputs[root / "docs/COLLOCATION_IMPORT.md"] = "\n".join(audit) + "\n"
    for path, content in outputs.items():
        if not check:
            path.write_bytes(content.encode())
        if path.read_bytes() != content.encode():
            raise ValueError(f"Asset does not match source: {path}")
    print(audit[2])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    write_assets(parser.parse_args().check)
