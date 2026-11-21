import sys
p = sys.argv[1] + '/Script.java'
s = open(p, encoding='utf-8').read()
new = open('_port/script_mid.java.txt', encoding='utf-8').read()
a = s.index('   /** 控制台：执行一段代码')
b = s.index('   // ---------------------------------------------------------------- 错误')
s = s[:a] + new + s[b:]
open(p, 'w', encoding='utf-8').write(s)
