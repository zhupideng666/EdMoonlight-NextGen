#!/bin/bash
# EdMoonlight OnlineConfig index rebuild. Run from cron every minute:
#   * * * * * /srv/cloudcfg/cloudcfg-rebuild.sh
#
# 索引完全由服务端生成，客户端不维护表：
#   incoming/<uid>/<hex username>/b/<xx>/<sha256>.json   ← 客户端 PUT 到自己的目录
# 1. 校验每个文件（文件名 = SHA-256、<= 256 KB、是含 modules 的 JSON 对象），发布到 public/b/。
# 2. 每个 uid 的作者名取自它"最新修改的文件"所在目录（改名后新目录生效）。
# 3. 配置名取自配置体里的 "name"，发布时间取文件自己的 mtime —— 都不信客户端在别处写的东西。
# 4. 仍兼容旧的 inbox/<uid>/<hex name>.jsonl（存量客户端），两种来源合并后去重。
# Needs: bash, jq (>= 1.6), sha256sum, flock, find, stat (GNU coreutils).
set -eu
ROOT=${CLOUDCFG_ROOT:-/srv/cloudcfg}
MAX=262144
umask 022
exec 9>"$ROOT/.rebuild.lock"
flock -n 9 || exit 0

# hex 用户名 → 明文（UTF-8）
htext() {
    printf '%b' "$(printf '%s' "$1" | sed 's/../\\x&/g')"
}

tmp=$(mktemp "$ROOT/public/.index.XXXXXX")
trap 'rm -f "$tmp" "$tmp.all"' EXIT
: > "$tmp.all"

# ---- 1. 各账号自己的目录
for udir in "$ROOT"/incoming/*/; do
    [ -d "$udir" ] || continue
    uid=$(basename "$udir")
    [[ "$uid" =~ ^[0-9a-f]{32}$ ]] || continue

    # 该账号最新修改的文件决定显示名（改名 → 新目录 → 新名字）
    newest=$(find "$udir" -type f -name '*.json' -printf '%T@ %p\n' 2>/dev/null | sort -rn | head -n 1 | cut -d' ' -f2- || true)
    [ -n "$newest" ] || continue
    # .../incoming/<uid>/<hex name>/b/<xx>/<sha>.json → 三层 dirname 到 <hex name>
    hexname=$(basename "$(dirname "$(dirname "$(dirname "$newest")")")")
    [[ "$hexname" =~ ^([0-9a-f]{2})+$ ]] || continue
    by=$(htext "$hexname")
    [ -n "$by" ] || continue

    for f in "$udir"*/*/*/*.json; do
        [ -f "$f" ] || continue
        h=$(basename "$f" .json)
        p=$(basename "$(dirname "$f")")
        ok=1
        case "$h" in *[!0-9a-f]*) ok=0 ;; esac
        [ ${#h} -eq 64 ] || ok=0
        [ "$ok" = 1 ] && [ "$p" = "${h:0:2}" ] || ok=0

        # 先读自己的元数据：文件可能因为 public 里已有同名内容而被丢弃
        [ "$ok" = 1 ] && [ "$(stat -c %s "$f")" -le "$MAX" ] || ok=0
        [ "$ok" = 1 ] && [ "$(sha256sum "$f" | cut -d' ' -f1)" = "$h" ] || ok=0
        [ "$ok" = 1 ] && jq -e 'type == "object" and (.modules | type == "object")' "$f" >/dev/null 2>&1 || ok=0

        if [ "$ok" = 1 ]; then
            n=$(jq -r 'if (.name | type) == "string" then .name else "" end' "$f" 2>/dev/null)
            s=$(stat -c %s "$f")
            t=$(stat -c %Y "$f")
            mkdir -p "$ROOT/public/b/$p"
            # 不能 mv：incoming 里的这份是“谁发布了什么”的唯一记录。内容复制到 public 供下载，
            # 条目留在原处；客户端下架（DELETE）删的也是它，表才会跟着消失。
            [ -f "$ROOT/public/b/$p/$h.json" ] || cp -f "$f" "$ROOT/public/b/$p/$h.json"
            if printf '%s' "$n" | grep -Eq '^[A-Za-z0-9_-]{1,32}$|^[^[:cntrl:]]{1,32}$'; then
                jq -cn --arg id "$h" --arg n "$n" --arg by "$by" --argjson s "$s" --argjson t "$t" \
                    '{id:$id, n:$n, by:$by, s:$s, t:$t}'
            fi
        else
            rm -f "$f"
        fi
    done >> "$tmp.all"

    # 清掉空目录（b/xx 和 hexname）
    find "$udir" -mindepth 1 -type d -empty -delete 2>/dev/null || true
done

# ---- 1b. 匿名目录：incoming/a/<发布密钥>/b/<xx>/<sha>.json（不需要登录）
# 作者名来自配置体的 "by"（客户端写，登录时是账号名，否则 Anonymous）；不可信，只做显示。
for sdir in "$ROOT"/incoming/a/*/; do
    [ -d "$sdir" ] || continue
    sec=$(basename "$sdir")
    [[ "$sec" =~ ^[0-9a-f]{32}$ ]] || continue

    for f in "$sdir"*/*/*.json; do
        [ -f "$f" ] || continue
        h=$(basename "$f" .json)
        p=$(basename "$(dirname "$f")")
        ok=1
        case "$h" in *[!0-9a-f]*) ok=0 ;; esac
        [ ${#h} -eq 64 ] || ok=0
        [ "$ok" = 1 ] && [ "$p" = "${h:0:2}" ] || ok=0

        [ "$ok" = 1 ] && [ "$(stat -c %s "$f")" -le "$MAX" ] || ok=0
        [ "$ok" = 1 ] && [ "$(sha256sum "$f" | cut -d' ' -f1)" = "$h" ] || ok=0
        [ "$ok" = 1 ] && jq -e 'type == "object" and (.modules | type == "object")' "$f" >/dev/null 2>&1 || ok=0

        if [ "$ok" = 1 ]; then
            n=$(jq -r 'if (.name | type) == "string" then .name else "" end' "$f" 2>/dev/null)
            a=$(jq -r 'if (.by | type) == "string" then .by else "" end' "$f" 2>/dev/null)
            s=$(stat -c %s "$f")
            t=$(stat -c %Y "$f")
            # 作者名只用于显示：1–64 个字符，不含控制字符和 §（先存原值再判断，否则拿到的是过滤后的数组）
            a=$(printf '%s' "$a" | jq -Rr '. as $s | ($s | explode | map(select(. < 32 or . == 127 or . == 167)) | length) as $bad | if $bad == 0 then $s else empty end' 2>/dev/null | head -c 64 || true)
            [ -n "$a" ] || a="Anonymous"
            mkdir -p "$ROOT/public/b/$p"
            [ -f "$ROOT/public/b/$p/$h.json" ] || cp -f "$f" "$ROOT/public/b/$p/$h.json"
            if printf '%s' "$n" | grep -Eq '^[A-Za-z0-9_-]{1,32}$|^[^[:cntrl:]]{1,32}$'; then
                jq -cn --arg id "$h" --arg n "$n" --arg by "$a" --argjson s "$s" --argjson t "$t" \
                    '{id:$id, n:$n, by:$by, s:$s, t:$t}'
            fi
        else
            rm -f "$f"
        fi
    done >> "$tmp.all"

    find "$sdir" -mindepth 1 -type d -empty -delete 2>/dev/null || true
done

# ---- 2. 旧的 inbox/<uid>/<hex username>.jsonl（存量客户端）
for d in "$ROOT"/inbox/*/; do
    [ -d "$d" ] || continue
    uid=$(basename "$d")
    [[ "$uid" =~ ^[0-9a-f]{32}$ ]] || continue
    f=$(ls -1t "$d"*.jsonl 2>/dev/null | head -n 1 || true)
    [ -n "$f" ] || continue
    hex=$(basename "$f" .jsonl)
    [[ "$hex" =~ ^([0-9a-f]{2})+$ ]] || continue
    by=$(htext "$hex")
    [ -n "$by" ] || continue
    jq -c -R --arg by "$by" '
        ($by | explode | map(select(. < 32 or . == 127 or . == 167)) | length) as $bad
        | select(($by | length) >= 1 and ($by | length) <= 64 and $bad == 0)
        | fromjson? | select(type == "object")
        | select((.id | type) == "string" and (.id | test("^[0-9a-f]{64}$")))
        | select((.n | type) == "string" and (.n | test("^[A-Za-z0-9_\\-\\p{Han}]{1,32}$")))
        | select((.s | type) == "number" and .s >= 0 and .s <= 262144)
        | select((.t | type) == "number")
        | {id, n, by: $by, s, t}' "$f" 2>/dev/null |
    while IFS= read -r line; do
        id=$(printf '%s' "$line" | jq -r .id)
        [ -f "$ROOT/public/b/${id:0:2}/$id.json" ] && printf '%s\n' "$line"
    done >> "$tmp.all"
done

# ---- 3. 去重（同一作者同名只留最新）+ 原子替换
jq -c -s 'group_by([.by, .n]) | map(max_by(.t)) | sort_by(-.t) | .[]' "$tmp.all" > "$tmp"
chmod 644 "$tmp"

if [ -f "$ROOT/public/index.jsonl" ] && cmp -s "$tmp" "$ROOT/public/index.jsonl"; then
    exit 0
fi

mv -f "$tmp" "$ROOT/public/index.jsonl"
rev=$(cat "$ROOT/public/rev" 2>/dev/null || echo 0)
case "$rev" in ''|*[!0-9]*) rev=0 ;; esac
printf '%s\n' "$((rev + 1))" > "$ROOT/public/.rev.tmp"
chmod 644 "$ROOT/public/.rev.tmp"
mv -f "$ROOT/public/.rev.tmp" "$ROOT/public/rev"
