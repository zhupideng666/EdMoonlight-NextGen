"""Lists asset files under src/client/resources/assets/moonlight that no Java source references (by path or file stem).
Usage: python port/unused_assets.py <subdir> [--delete]"""
import os, sys, glob

here = os.path.dirname(os.path.abspath(__file__))
root = os.path.join(here, '..', 'src', 'client', 'java')
assets = os.path.join(here, '..', 'src', 'client', 'resources', 'assets', 'moonlight')
sub = sys.argv[1]
delete = '--delete' in sys.argv

text = ''
for p in glob.glob(os.path.join(root, '**', '*.java'), recursive=True):
    text += open(p, encoding='utf-8', errors='replace').read()

base = os.path.join(assets, sub)
unused, total = [], 0
for dp, _, fns in os.walk(base):
    for f in fns:
        full = os.path.join(dp, f)
        rel = os.path.relpath(full, assets).replace(os.sep, '/')
        stem = rel.rsplit('.', 1)[0]
        inner = os.path.relpath(full, base).replace(os.sep, '/').rsplit('.', 1)[0]
        name = f.rsplit('.', 1)[0]
        refd = any(k in text for k in ('"' + rel, '"' + stem, '"' + inner + '"', '"' + inner + '.', '/' + f + '"', '"' + name + '"'))
        if not refd:
            size = os.path.getsize(full)
            unused.append((size, rel))
            total += size
unused.sort(reverse=True)
print(len(unused), 'unreferenced files,', total // 1048576, 'MB')
for size, rel in unused[:40]:
    print(f'{size // 1024:8} KB  {rel}')
if delete:
    for _, rel in unused:
        os.remove(os.path.join(assets, rel))
    print('deleted')
