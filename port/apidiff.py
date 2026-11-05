"""Per-class API diff 1.21.11 -> 26.2 for every game class the NextGen client imports.

Writes apidiff/<pkg.Class>.txt with removed / added public+protected member signatures,
and apidiff/_missing_classes.txt for imports that no longer exist in 26.2.
"""
import os, re, sys, collections

ROOT = os.path.dirname(os.path.abspath(__file__))
OLD = os.path.join(ROOT, 'src12111', 'src', 'main', 'java')
NEW = os.path.join(ROOT, 'src262')
CLIENT = sys.argv[1] if len(sys.argv) > 1 else r'F:\moonlight\Moonlight\EdMoonlight nextgen\src\client\java'
OUT = os.path.join(ROOT, 'apidiff')
os.makedirs(OUT, exist_ok=True)

SIG = re.compile(r'^\s*(?:@\w+(?:\([^)]*\))?\s+)*((?:public|protected)\s[^;{=]*?\b(\w+)\s*\(([^)]*)\))', re.M)
FIELD = re.compile(r'^\s*((?:public|protected)\s+(?:static\s+|final\s+|volatile\s+)*[\w<>\[\],.? @]+?\s+(\w+))\s*[;=]', re.M)


def norm(s):
    s = re.sub(r'\bfinal\s+', '', s)
    s = re.sub(r'@\w+(\.\w+)*\s*', '', s)
    s = re.sub(r'\s+', ' ', s)
    # parameter names differ between decompilers: keep only types
    def params(m):
        ps = [p.strip() for p in m.group(1).split(',') if p.strip()]
        return '(' + ', '.join(p.rsplit(' ', 1)[0] if ' ' in p else p for p in ps) + ')'
    return re.sub(r'\(([^)]*)\)', params, s).strip()


def members(path):
    src = open(path, encoding='utf-8', errors='replace').read()
    ms = {norm(m.group(1)) for m in SIG.finditer(src)}
    fs = {norm(m.group(1)) for m in FIELD.finditer(src) if '(' not in m.group(1)}
    return ms | fs


imports = collections.Counter()
for dp, _, fns in os.walk(CLIENT):
    for fn in fns:
        if fn.endswith('.java'):
            for m in re.finditer(r'^import\s+(net\.minecraft\.[\w.]+|com\.mojang\.[\w.]+);', open(os.path.join(dp, fn), encoding='utf-8', errors='replace').read(), re.M):
                imports[m.group(1)] += 1

missing = []
for imp, n in sorted(imports.items()):
    parts = imp.split('.')
    # outer class file for nested imports
    for k in range(len(parts), 0, -1):
        rel = os.path.join(*parts[:k]) + '.java'
        if os.path.exists(os.path.join(OLD, rel)):
            break
    else:
        continue
    newp = os.path.join(NEW, rel)
    if not os.path.exists(newp):
        missing.append(f'{n:4} {imp}')
        continue
    old_m, new_m = members(os.path.join(OLD, rel)), members(newp)
    rem, add = sorted(old_m - new_m), sorted(new_m - old_m)
    if rem:
        with open(os.path.join(OUT, '.'.join(parts[:k]) + '.txt'), 'w', encoding='utf-8') as f:
            f.write(f'# {".".join(parts[:k])}  (imported {n}x)\n## removed / changed in 26.2\n')
            f.writelines(f'- {r}\n' for r in rem)
            f.write('## new in 26.2\n')
            f.writelines(f'+ {a}\n' for a in add)
with open(os.path.join(OUT, '_missing_classes.txt'), 'w', encoding='utf-8') as f:
    f.write('\n'.join(missing) + '\n')
print(len(imports), 'imports;', len(missing), 'missing classes;', len(os.listdir(OUT)) - 1, 'changed classes')
