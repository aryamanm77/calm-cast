"""Regenerate assets from the original user TSV, or --check a build without changing files."""
import collections, hashlib, json, sys
from pathlib import Path
root = Path(__file__).resolve().parents[1]
base = root/'app/src/main/assets/collocation'
raw = (base/'v1.tsv').read_bytes()
verbs = 'MAKE DO TAKE HAVE GIVE GET PUT SET GO COME'.split()
expected = [f'{verb.lower()}-{n:03}' for verb in verbs for n in range(1, 91 if verb=='MAKE' else 101)]
rows, original = [], []
category = verb = ''
for line in raw.decode('utf8').splitlines():
    if line.startswith('## '):
        verb, category = line[3:], ''
    elif line.startswith('### '):
        category = line[4:]
    elif '\t' in line:
        uid, phrase, example = line.split('\t')
        assert all(field.strip() for field in [uid, verb, category, phrase, example])
        original.append((verb, category, line))
        rows.append(dict(id=uid,verb=verb,category=category,phrase=phrase,example=example,sourceOrder=len(rows)+1,version=1))
assert len(rows)==len({r['id'] for r in rows})==990
assert [r['id'] for r in rows] == expected
asset=json.dumps(rows,ensure_ascii=False,separators=(',',':')).encode()
check='--check' in sys.argv
out=base/'v1.json'
if not check: out.write_bytes(asset)
assert out.read_bytes()==asset
restored=json.loads(out.read_bytes())
assert [(r['verb'],r['category'],'\t'.join(r[k] for k in ('id','phrase','example'))) for r in restored]==original
groups=collections.Counter((v,c) for v,c,_ in original)
audit=['# Collocation import audit','',f'Version 1 · 990 distinct IDs · {len(groups)} categories · 990 exact round trips.','',
       'All verb, category, ID, phrase and example fields are nonempty. Every ID matches its expected position.', '',
       'TSV SHA-256 `'+hashlib.sha256(raw).hexdigest()+'`','', 'JSON SHA-256 `'+hashlib.sha256(asset).hexdigest()+'`']
for v in verbs:
    audit.extend(['',f'## {v} · {sum(n for (verb,c),n in groups.items() if verb==v)}',''])
    audit.extend(f'- {c} · {n}' for (verb,c),n in groups.items() if verb==v)
path=root/'docs/COLLOCATION_IMPORT.md'
report='\n'.join(audit)+'\n'
if not check: path.write_text(report,encoding='utf8')
assert path.read_text(encoding='utf8')==report
print(audit[2])
