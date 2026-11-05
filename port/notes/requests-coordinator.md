
## from gui
- **build.gradle**: add `embed('net.raphimc:MinecraftAuth:5.0.1-20260217.194827-4') { exclude group: 'com.google.code.gson', module: 'gson' }`
  (same line as MCP-Reborn/build.gradle; jar already in the Gradle cache). Used by `gui/main/alt/utils/AltLoginThread`
  for the 1.8 alt-manager e-mail/password Microsoft login (1.8 used vendored OpenAuth `loginWithCredentials`). Then refresh
  `build/client-classpath.txt`.
