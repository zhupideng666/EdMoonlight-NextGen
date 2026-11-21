"""Mechanical LuaJ -> Js/Args rewrites (bracket aware). Usage: python luatojs.py File.java ..."""
import re
import sys


def match_paren(s, i):
    """s[i] == '(' -> index of matching ')'. Skips strings/chars."""
    depth = 0
    j = i
    while j < len(s):
        c = s[j]
        if c == '"' or c == "'":
            q = c
            j += 1
            while j < len(s) and s[j] != q:
                if s[j] == '\\':
                    j += 1
                j += 1
        elif c == '(':
            depth += 1
        elif c == ')':
            depth -= 1
            if depth == 0:
                return j
        j += 1
    raise ValueError('unbalanced at %d' % i)


def split_args(s):
    out, depth, cur, j = [], 0, '', 0
    while j < len(s):
        c = s[j]
        if c in '"\'':
            q = c
            k = j + 1
            while k < len(s) and s[k] != q:
                if s[k] == '\\':
                    k += 1
                k += 1
            cur += s[j:k + 1]
            j = k + 1
            continue
        if c in '([{':
            depth += 1
        elif c in ')]}':
            depth -= 1
        if c == ',' and depth == 0:
            out.append(cur)
            cur = ''
        else:
            cur += c
        j += 1
    out.append(cur)
    return [x.strip() for x in out]


SET_CALL = re.compile(r'(\w+(?:\.\w+)*)\.(?:set|rawset)\(("\w+"), Lua\.(fn|fn1|proc|method|method1)\(')


def rewrite_defs(s):
    while True:
        m = SET_CALL.search(s)
        if not m:
            return s
        obj, key, kind = m.group(1), m.group(2), m.group(3)
        inner_open = m.end() - 1
        inner_close = match_paren(s, inner_open)
        outer_close = inner_close + 1
        if s[outer_close] != ')':
            raise ValueError('unexpected shape near ' + s[m.start():m.start() + 80])
        args = split_args(s[inner_open + 1:inner_close])
        body = args[-1]
        if kind == 'proc':
            body = body.replace('return LuaValue.NONE;', 'return;')
            rep = 'Js.defProc(%s, %s, %s)' % (obj, key, body)
        else:
            body = body.replace('return LuaValue.NONE;', 'return null;')
            rep = 'Js.def(%s, %s, %s)' % (obj, key, body)
        s = s[:m.start()] + rep + s[outer_close + 1:]


def rewrite_rawset_values(s):
    # x.rawset("k", LuaValue.valueOf(expr));  /  x.set("k", LuaValue.valueOf(expr));
    pat = re.compile(r'(\w+(?:\.\w+)*)\.(?:set|rawset)\(("\w+"|\d+), LuaValue\.valueOf\(')
    while True:
        m = pat.search(s)
        if not m:
            break
        open_i = m.end() - 1
        close_i = match_paren(s, open_i)
        if s[close_i + 1] != ')':
            raise ValueError('shape ' + s[m.start():m.start() + 80])
        expr = s[open_i + 1:close_i]
        s = s[:m.start()] + 'Js.set(%s, %s, %s)' % (m.group(1), m.group(2), expr) + s[close_i + 2:]
    pat2 = re.compile(r'(\w+(?:\.\w+)*)\.(?:set|rawset)\(("\w+"), Lua\.of\(')
    while True:
        m = pat2.search(s)
        if not m:
            break
        open_i = m.end() - 1
        close_i = match_paren(s, open_i)
        expr = s[open_i + 1:close_i]
        s = s[:m.start()] + 'Js.set(%s, %s, %s)' % (m.group(1), m.group(2), expr) + s[close_i + 2:]
    return s


SIMPLE = [
    (r'Lua\.([fdibs])\((\w+), (\d+), ', r'\2.\1(\3, '),
    (r'Lua\.([fdibs])\((\w+), ("\w+"), ', r'Js.\1(\2, \3, '),
    (r'Lua\.color\((\w+), (\d+), ', r'\1.color(\2, '),
    (r'Lua\.color\(', 'Js.color('),
    (r'\.checkjstring\((\d+)\)', r'.str(\1)'),
    (r'\.checkfunction\((\d+)\)', r'.fn(\1)'),
    (r'\.checktable\((\d+)\)', r'.obj(\1)'),
    (r'\.checkdouble\((\d+)\)', r'.num(\1)'),
    (r'\.checkint\((\d+)\)', r'.integer(\1)'),
    (r'\.optjstring\((\d+), ', r'.s(\1, '),
    (r'\.subargs\(', '.sub('),
    (r'\.narg\(\)', '.n()'),
    (r'throw new LuaError\(', 'throw Js.error('),
    (r'new LuaTable\(\)', 'Js.obj()'),
    (r'\bLuaTable\b', 'Scriptable'),
    (r'\bVarargs\b', 'Args'),
    (r'LuaValue\.NIL\b', 'null'),
    (r'LuaValue\.NONE\b', 'null'),
    (r'LuaValue\.TRUE\b', 'true'),
    (r'LuaValue\.FALSE\b', 'false'),
    (r'Lua\.argb\(', 'Js.argb('),
    (r'Lua\.parseHex\(', 'Js.parseHex('),
    (r'Lua\.awt\(', 'Js.awt('),
    (r'Lua\.strings\(', 'Js.strings('),
    (r'Lua\.typeName\(', 'Js.typeName('),
    (r'for \(LuaValue (\w+) : Lua\.array\(', r'for (Object \1 : Js.list('),
]


def rewrite_plain_sets(s):
    # x.set("k", expr) / x.set(i, expr) with 2 args on a Scriptable -> Js.set(x, "k", expr)
    pat = re.compile(r'(?<![\w.])(\w+)\.set\(')
    scriptables = set(re.findall(r'\bScriptable (\w+)\b', s)) | {'ctx', 'handle'}
    pos = 0
    while True:
        m = pat.search(s, pos)
        if not m:
            return s
        open_i = m.end() - 1
        try:
            close_i = match_paren(s, open_i)
        except ValueError:
            pos = m.end()
            continue
        args = split_args(s[open_i + 1:close_i])
        name = m.group(1)
        if len(args) == 2 and name in scriptables:
            rep = 'Js.set(%s, %s, %s)' % (name, args[0], args[1])
            s = s[:m.start()] + rep + s[close_i + 1:]
            pos = m.start() + len(rep)
        else:
            pos = m.end()


def rewrite_index_tables(s):
    """Scriptable X = Js.obj() later filled with Js.set(X, i++ / i + 1 / n, v) -> 0-based Js.newArr()."""
    for name in set(re.findall(r'Js\.set\((\w+), (?:\w+\+\+|\w+ \+ 1|\d+),', s)):
        s = re.sub(r'Scriptable %s = Js\.obj\(\);' % name, 'Scriptable %s = Js.newArr();' % name, s)
        s = re.sub(r'Js\.set\(%s, (\w+) \+ 1, ' % name, r'Js.set(%s, \1, ' % name, s)
        s = re.sub(r'Js\.set\(%s, (\d+), ' % name, lambda m: 'Js.set(%s, %d, ' % (name, int(m.group(1)) - 1), s)
    # counters that were 1-based ("int i = 1;" followed by Js.set(list, i++, ...))
    s = re.sub(r'int (\w+) = 1;(?=(?:(?!int \1 =).)*?Js\.set\(\w+, \1\+\+,)', r'int \1 = 0;', s, flags=re.S)
    return s


def convert(s):
    s = re.sub(r'import org\.luaj\.vm2\.[\w.]+;\n', '', s)
    s = rewrite_defs(s)
    s = rewrite_rawset_values(s)
    for a, b in SIMPLE:
        s = re.sub(a, b, s)
    s = rewrite_plain_sets(s)
    s = rewrite_index_tables(s)
    if 'Scriptable' in s and 'import org.mozilla.javascript.Scriptable;' not in s:
        s = s.replace('\nimport ', '\nimport org.mozilla.javascript.Scriptable;\nimport ', 1)
    return s


if __name__ == '__main__':
    for p in sys.argv[1:]:
        src = open(p, encoding='utf-8').read()
        out = convert(src)
        open(p, 'w', encoding='utf-8').write(out)
        left = len(re.findall(r'\bLua(Value|Error)?\b|LuaValue', out))
        print(p, 'remaining Lua refs:', left)
