# 配置市场（OnlineConfig）

ClickGUI 的 Config 页顶部有 **My Configs | Market** 切换。My Configs 是原来的本地配置卡片，每张卡片多了一个 **Publish** 按钮；Market 列出所有人发布的配置。指令也合进了 `.config`。

登录沿用 IRC 的网站账号（`.irc login`，浏览器授权）。浏览和下载不需要登录，发布和下架需要。

服务端只有 nginx 静态文件、WebDAV `PUT` 和每分钟一次的 cron。nginx 用 `auth_request` 把上传请求里的 IRC token 交给已有的网站后端（`server/irc/irc_auth.py` 的 `GET /api/irc/cfg-auth`）校验。没有新增服务，也没有新增数据库。

## 部署状态

`/cfg/` 挂在现有站点 `https://edmoonlight.online` 下（`/etc/nginx/sites-enabled/edmoonlight-online` 里一行 `include`，复用通配符证书，走 Cloudflare 代理）。数据在 `/srv/cloudcfg/{public,incoming,inbox}`，root crontab 每分钟跑 `/srv/cloudcfg/cloudcfg-rebuild.sh`。

**2026-11-29 已升级到 IRC 登录并上线**：`server/irc/irc_auth.py` 已部署到 `/opt/edmoonlight-api/`（备份 `irc_auth.py.bak-20261129-123442`，库备份 `data/app.db.bak-20261129-1236`），API 已重启，snippet 和 cron 脚本已换成新版。用真实 token 验过完整链路：`PUT` blob 201 → `PUT inbox.jsonl` 201 → 落盘 `inbox/<uid>/<十六进制用户名>.jsonl` → cron 合并出 `"by":"User"` → 公网可读。`htpasswd` 与 `ping` 已不再使用。

升级时记录的三点：

1. **不能用 `if` 比较认证结果**。`$remote_user` 和 `auth_request_set` 的变量都在 access 阶段才赋值，`if` 在更早的 rewrite 阶段执行，读到的永远是空串。所以 inbox 的落盘路径直接用认证结果拼出来（`alias /srv/cloudcfg/inbox/$cfg_uid/$cfg_name.jsonl`），URL 里不带用户名。
2. **上传体积**。站点全局 `client_max_body_size 64k`，每个上传 location 里单独覆盖成 `262144`，否则 256 KB 以内的配置也会先被 413。
3. **`auth_request` 子请求里不要显式设置 `Authorization` 头**。`$http_authorization` 在子请求上下文里是空的，显式写 `proxy_set_header Authorization $http_authorization;` 会用空值覆盖 nginx 本来自动转发的原头，后端因此恒收到 401。删掉这一行就好（`proxy_pass_request_headers` 默认会把原请求头带过去）。

**2026-12-04：索引改为服务端生成，客户端不再维护条目表。**

- 客户端 `upload()` 只剩一个 `PUT`（原来是 HEAD + PUT + GET 表 + PUT 表共 5 步），下架是一个 `DELETE`。
- `editInbox()` 整段删除。原来那套"读自己的表 → 改 → 整份写回"在 GET 失败时会拿空表覆盖，把该账号所有历史条目清掉（11-29 实际发生过一次）。
- nginx：上传路径改成 `incoming/$cfg_uid/$cfg_name/b/<xx>/<sha>.json`，`dav_methods PUT DELETE`。
- cron 扫 `incoming/<uid>/<十六进制用户名>/b/<xx>/*.json`：校验 SHA-256 → **`cp` 到 `public/b/`（不 `mv`）** → 从配置体读 `name`、从文件 mtime 读 `t`、从目录读作者名。
- **不能 `mv`**：迁移时踩过一次 —— `mv` 会让 `incoming` 变成空队列，第二次 cron 就生成空索引覆盖掉整张表。`incoming` 必须保留，它是"谁发布了什么"的唯一记录。
- 旧 `inbox/<uid>/<hex>.jsonl` 仍被 cron 合并（存量客户端兼容），存量 6 条已补迁到新目录，两种来源合并去重后表仍是 6 条。

## 协议

| 请求 | 说明 | 缓存 |
|---|---|---|
| `GET /cfg/rev` | 索引版本号，约 20 B | `max-age=10` |
| `GET /cfg/index.jsonl` | 每行 `{"id","n","by","s","t"}` | `max-age=300` |
| `GET /cfg/b/<hash前2>/<hash>.json` | 配置体，按 SHA-256 寻址 | `max-age=31536000, immutable` |
| `PUT /cfg/upload/b/<密钥>/<hash前2>/<hash>.json` | **不需要登录**。密钥是客户端自己生成的 32 位十六进制 | `no-store` |
| `DELETE /cfg/upload/b/<密钥>/<hash前2>/<hash>.json` | **不需要登录**。路径里的密钥对不上就 404，删不到别人的 | `no-store` |
| `PUT`/`DELETE /cfg/upload/b/<hash前2>/<hash>.json` | 登录用户的老路径（兼容），存进账号目录 | `no-store` |

### 2026-12-04：发布不再需要登录

一万个用户各拉一次索引也才 **7.7 MB**（773 B × 10000），带宽不是成本，所以去掉了发布门槛。代价是没有账号就没有归属，下架会变成"谁都能删"。

做法：客户端第一次发布时生成一个 32 位十六进制密钥，存在 `EdMoonlight-NextGen/cloud-cache/secret.txt`，服务端把它拼进路径（`incoming/a/<密钥>/b/…`）。谁能给出这个路径，谁就能删 —— 密钥不在网络上传输语义里暴露给别人，64 bit 也猜不出来。

- 作者名：登录了写账号名，没登录写 `Anonymous`（配置体里的 `by`，**只做显示，不可信**）。
- 限流：`/etc/nginx/conf.d/04-cloudcfg-anon.conf` 里 `limit_req_zone … rate=30r/m burst=20`，按 IP。正常发布只有一个请求，刷屏成本随时间线性上升。
- 登录仍然有用（发布显示账号名、识别"我的"），但**不再是前置条件**。

**索引不由客户端维护。** 服务端把每份配置存在 `incoming/<uid>/<十六进制用户名>/b/<xx>/<sha>.json`，cron 每分钟扫一遍：
作者名取自目录（网站账号，配置体里写什么都不算），配置名取自配置体的 `name`，发布时间取文件自己的
修改时间，拼成 `index.jsonl`。所以发布是一个 `PUT`、下架是一个 `DELETE`，客户端之间不可能互相覆盖 ——
2026-11-29 那版用"自己的条目表整份回写"，一次读失败就会把历史条目清空，已经在 12-04 换掉。

需登录的请求带 `Authorization: Bearer <IRC token>`。nginx 的 `auth_request` 调 `GET /api/irc/cfg-auth`：

- 204：附带 `X-Cfg-Uid`（`sha256("cloudcfg:" + 用户 id)` 的前 32 位十六进制，改名不变）和 `X-Cfg-Name`（用户名 UTF-8 的十六进制，最多 64 个字符）。两个值都是十六进制，拼进路径不会出现 `/` 或 `..`。
- 401：token 无效、过期或已注销。403：账号被禁用。

字段：`id` 配置体的 SHA-256，`n` 名字，`by` 作者（cron 按账号写入，客户端填什么都不算），`s` 字节数，`t` 发布时间（Unix 秒）。

配置体：

```json
{"v":1,"name":"HypixelLegit","modules":{...ModuleConfig...},"widgets":{...WidgetConfig...}}
```

只同步 `ModuleConfig` 与 `WidgetConfig`。`account.json` 不在白名单里，永远不会上传。

## 客户端

代码：`config/CloudConfigStore.java`（网络与缓存）、`gui/click/dropdown/ConfigMarket.java`（Market 视图）、`gui/click/dropdown/ConfigPage.java`（切换、Publish / Update 按钮、Shared 标记）、`command/impl/ConfigCommand.java`（指令）。

拉取分三级，每级单独缓存（内存 + `EdMoonlight-NextGen/cloud-cache/`）：

1. `fetchRev()`：带 `If-None-Match`，10 秒内重复调用不发请求。版本没变就到此为止。
2. `fetchIndex()`：版本变了才拉，同样带 `If-None-Match`，没变时服务端回 304。
3. `fetchEntry(id)`：在列表里选中某一行时才拉。磁盘缓存按哈希校验，内容永不过期。

打开 Market 只会发出一个 rev 请求（切到 Config 页时也会拉一次，卡片上的 Shared 标记要用）。搜索、排序（Newest / Name / Author / Size）和 All / Mine 过滤都在内存里做。

### Market 界面

左边是列表，每行显示名字、作者、发布时间，自己发布的带 Yours，正在试用的带 Trying。方向键上下切换，Enter 试用，直接打字就开始搜索。

右边是选中配置的详情：名字、作者、大小、分享码、简介，以及和 My Configs 卡片一样的分类指纹（每类开了几个模块），下面是“应用后会开 / 关哪些模块”。高度不够时，指纹排成两列，“应用后”一段不画。下载完成前显示灰色占位条，布局不会跳。

详情下面的按钮：

- **Try it**：直接用上，可以撤销。第一次试用前记下当前模块和 HUD 状态，连续试用几份也只回到最初那份。顶部出现一条提示，带 **Keep it** 和 **Revert**：
  - Revert：回到试用前的设置。
  - Keep it：存成本地配置并切过去，原来的本地配置文件不变。
- **Save to My Configs**：存成本地配置 `configs/<名字>.json`，只存模块部分（HUD 布局是全局的，不覆盖）。重名时加 `-2`、`-3`，不覆盖已有文件。
- **Share**：复制 `.config get <分享码>` 到剪贴板。
- **Unpublish**：只有自己的条目有，点两次才下架，本地配置不受影响。

### 发布

右上角的 **Publish**，或 My Configs 卡片上的 **Publish**（已发布过的显示 **Update**，卡片上有 Shared 标记），都会在 Market 的详情区打开发布表单：

1. 选一份本地配置。放得下时是一排胶囊，放不下时变成 `< 名字 2/9 >` 切换。
2. 市场里的名字：默认取本地名，不合规的字符换成 `_`。输入框只收合规字符；和自己已发布的同名时提示会替换。
3. 一行简介（可选，最多 80 字，去掉颜色码和控制字符），存在配置体里。
4. 下面是这份配置的分类指纹，确认发的是对的。

点 Publish 后按钮显示 Publishing…，完成后详情区显示分享码，带 **Copy code**、**View it**（在列表里选中它）和 **Done**。失败原因显示在按钮上方。没登录时表单只显示 **Sign in**（走 IRC 的浏览器授权）。

发布内容：正在使用的配置先保存一次，取内存状态；其他配置读磁盘文件，再加上当前 HUD 布局。检查不超过 256 KB 且能被 `JsonParser` 解析，算 SHA-256，然后 `HEAD /cfg/b/...`：返回 200 说明服务器已有同样的内容，跳过 `PUT`。最后读回自己的 inbox，替换同名条目，整份 `PUT` 回去。

所有请求都是异步的，连接超时 3 秒，请求超时 6 秒。网络失败时显示 Offline，列表沿用本地缓存，GUI 不会卡住。回调在 HttpClient 线程上，界面和聊天提示都经 `mc.execute(...)` 回主线程。

默认服务器 `https://edmoonlight.online`，可以用 `-Dedmoonlight.cloudcfg.server=<地址>` 换。

### 安全

- 不再有单独的凭据文件。token 就是 IRC 的那一个（`EdMoonlight-NextGen/irc/account.json`），只发给上传接口，读公开内容时不带。
- 服务器地址必须是 `https://`。只有 `127.0.0.1` / `localhost` 允许 `http://`，供本机调试。
- 配置名只接受字母、数字、汉字、`_`、`-`，1–32 个字符，所以 `..`、`/`、`\` 都进不来，Get 写本地文件也安全。名字不合规的本地配置要先另存一个名字才能发布。
- 服务端返回的索引逐行校验：`id` 必须是 64 位十六进制，作者名不超过 64 个字符且不含控制字符和 `§`。不合格的行直接丢弃。
- 下载的配置要先通过三项检查：不超过 256 KB、SHA-256 与 `id` 一致、能解析成含 `modules` 对象的 JSON。任何一项失败都整份丢弃，本地配置不变。
- Try 永远不落盘：试用期间 `ConfigManager` 保存当前配置和 HUD 布局时，写的是试用前记下的状态（`CloudConfigStore.trialOverride`），退出游戏也一样。加载、保存或新建本地配置会结束试用，保留当时的内存状态。

### 指令

```
.config market [过滤词]        列出市场里的配置（最多 20 条）
.config market open            打开 ClickGUI 的 Market
.config publish <本地配置>      发布到市场（同名覆盖自己的条目）；别名 upload
.config try <名字|分享码>       试用，不写盘
.config revert                  撤销试用，回到原来的设置
.config get <名字|分享码>       存成本地配置
.config share <名字>            复制 ".config get <分享码>" 到剪贴板
.config unpublish <名字>        从市场下架
```

分享码是 `id` 的前 12 位，也接受 8 位以上的前缀。按名字查找时，同名的优先选自己的。市场名字的补全只按前缀展开，`.config unpublish a` 不会被展开成另一个名字里包含 `a` 的配置。

## 升级到 IRC 登录

1. **后端**：把 `server/irc/irc_auth.py` 部署到 API 所在位置，重启 API。新增的 `GET /api/irc/cfg-auth` 复用 `_verify()`，不改表结构。`server/irc/test_irc.py::test_cfg_auth_for_config_market` 覆盖了 204 / 401 / 403、注销和禁用。
2. **nginx**：用 `deploy/edmoonlight-cloudcfg.conf` 覆盖 `/etc/nginx/snippets/edmoonlight-cloudcfg.conf`。需要 `ngx_http_auth_request_module`（`nginx -V 2>&1 | grep -o with-http_auth_request_module`）。snippet 默认把校验请求发到 `http://127.0.0.1:8787`（`irc_server.py` 的 `IRC_VERIFY_URL` 用的也是这个地址）。如果 API 不在 edmoonlight.online 这台机器上，改 snippet 顶部的 `$cfg_auth_upstream`。
3. **cron**：用 `deploy/cloudcfg-rebuild.sh` 覆盖 `/srv/cloudcfg/cloudcfg-rebuild.sh`。它现在是 bash 脚本，需要 `jq` 1.6 以上（用到 `\p{Han}`）。inbox 布局改成 `inbox/<uid>/<十六进制用户名>.jsonl`，旧的 `inbox/<user>.jsonl` 平铺文件会被忽略，可以删掉。
4. **清理**：`/srv/cloudcfg/htpasswd` 和 `/srv/cloudcfg/ping` 不再使用。
5. `sudo nginx -t && sudo systemctl reload nginx`，然后跑下面的检查。

### 部署时踩过的两个坑（2026-11-29 真实部署记录）

1. **不要写 `proxy_set_header Authorization $http_authorization;`**。`auth_request` 子请求里这个变量是空的，显式设置会用空值覆盖掉 nginx 本来自动转发的原请求头，于是后端永远收到 401。实测：带正确 token 的 `PUT /cfg/upload/b/…` 返回 401，删掉这一行立刻变 201。签名写法本身没问题——把 `/_cfg_auth` 临时暴露出来单独 curl 能正常返回 204，因为那是普通请求，不是子请求。
2. **rebuild 脚本里不能用 `test("[\\u0000-\\u001f\\u007f\\u00a7]")` 判控制字符**。jq 用的 Oniguruma 不把字符类里的 `\u0000` 当成 NUL，而是把 `u`、`0`、`1` 这些字母当成字符类成员，于是 `"User"` 这种普通名字也会命中，取反后整行被丢掉——表现是所有人都发布成功（201），但索引永远是空的、`rev` 一直是 0。改成：
   ```jq
   ($by | explode | map(select(. < 32 or . == 127 or . == 167)) | length) == 0
   ```

这两个问题都只在真实 nginx + 真实 jq 下才暴露，客户端自测用的 mock 覆盖不到；上线后如果「上传 201 但市场里看不到」，先查这两处。

```sh
B=https://edmoonlight.online
T=<你的 IRC token，在 EdMoonlight-NextGen/irc/account.json>
curl -s -o /dev/null -w '%{http_code}\n' -T /dev/null $B/cfg/upload/inbox.jsonl                           # 401
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer nope" -T /dev/null $B/cfg/upload/inbox.jsonl  # 401
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $T" $B/cfg/upload/inbox.jsonl          # 404（还没发布过）
head -c 300000 /dev/zero > /tmp/big.json
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $T" -T /tmp/big.json \
  $B/cfg/upload/b/00/0000000000000000000000000000000000000000000000000000000000000000.json           # 413
curl -s -o /dev/null -w '%{http_code}\n' -X DELETE $B/cfg/rev                                              # 403
E=$(curl -sI $B/cfg/index.jsonl | awk -F': ' 'tolower($1)=="etag"{print $2}' | tr -d '\r')
curl -s -o /dev/null -w '%{http_code}\n' -H "If-None-Match: $E" $B/cfg/index.jsonl                       # 304
```

### cron 做的事

1. 检查 `incoming/b/` 里的每个文件：文件名与 SHA-256 一致、不超过 256 KB、是含 `modules` 的 JSON 对象。通过的移到 `public/b/`，其余删除。未经校验的内容不会公开。
2. 合并 `inbox/<uid>/`：每个 uid 只取最新的那个文件（账号改名后文件名变了，旧文件被删除），文件名解码出的用户名写进 `by`。只保留配置体已发布的行，同一作者同名只留最新一条。
3. 新索引与旧的不同时，原子替换 `index.jsonl`，并把 `rev` 加一。

账号改名后，下一次发布会从空列表开始（新文件名下还没有内容），改名前发布的条目会在 cron 删掉旧文件后从市场消失，需要重新发布。

## 自测

客户端自测不需要真实服务器：`.\gradlew.bat runClient -Pgametest=market`。它在 `127.0.0.1` 上启动一个按上面语义写的假服务端（`core/test/OnlineConfigMock.java`），结果写进 `run/edtest/result.txt`，截图在 `run/edtest/screenshots/market*.png`。
