"""For every hunk of game.diff that calls into the client (Hooks / wtf.moonlight / EdMoonlight marker),
print the enclosing 1.21.11 method and whether a method of that name still exists in the 26.2 class."""
import os, re, sys

ROOT = os.path.dirname(os.path.abspath(__file__))
OLD = os.path.join(ROOT, 'src12111', 'src', 'main', 'java')
NEW = os.path.join(ROOT, 'src262')
METH = re.compile(r'^\s{4}(?:@\w+\s+)*(?:public |protected |private |static |final |synchronized |abstract )*[\w<>\[\],.? ]+?\s(\w+)\s*\([^;]*$')

d = open(os.path.join(ROOT, 'game.diff'), encoding='utf-8').read()
filt = sys.argv[1] if len(sys.argv) > 1 else ''
for f in re.split(r'^diff --git ', d, flags=re.M)[1:]:
    name = f.split('\n')[0].split(' b/')[-1].replace('src/main/java/', '')
    if filt not in name or name.startswith('com/cubk'):
        continue
    oldp = os.path.join(OLD, name)
    newp = os.path.join(NEW, name)
    if not os.path.exists(oldp):
        continue
    old = open(oldp, encoding='utf-8', errors='replace').read().split('\n')
    new = open(newp, encoding='utf-8', errors='replace').read() if os.path.exists(newp) else ''
    out = []
    for h in re.finditer(r'^@@ -(\d+),?\d* \+\d+,?\d* @@.*\n((?:[ +\-\\].*\n?)*)', f, re.M):
        body = h.group(2)
        added = [l for l in body.split('\n') if l.startswith('+')]
        if not any(('Hooks.' in l or 'wtf.moonlight' in l) for l in added):
            continue
        ln = int(h.group(1)) - 1
        meth = '?'
        for i in range(min(ln + 3, len(old) - 1), -1, -1):
            m = METH.match(old[i])
            if m:
                meth = m.group(1)
                break
        hook = re.findall(r'(?:Hooks\.(?:handler\(\)\.)?|events\.\w+\.)(\w+)', ' '.join(added))
        exists = bool(re.search(r'\b' + re.escape(meth) + r'\s*\(', new))
        out.append(f'  {meth:32} {"ok " if exists else "GONE" if new else "NOCLASS"}  {",".join(dict.fromkeys(hook))}')
    if out:
        print(name)
        print('\n'.join(dict.fromkeys(out)))
