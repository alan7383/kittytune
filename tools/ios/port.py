"""Finds which Android sources the iOS module can compile, and writes ios/ported.txt.

A file is tried when every type it imports exists on iOS (library or compat layer) and every app file it
uses is tried too; the compiler then drops the ones that still fail. Prints what blocks the rest.
"""
import collections, glob, os, re, subprocess, sys
ROOT = 'app/src/main/java/'
LIB = re.compile(r'(kotlin|kotlinx\.(coroutines|serialization|collections\.immutable)|androidx\.compose\.(runtime|foundation|animation|material3|ui|material\.icons)|androidx\.(lifecycle|navigation)|com\.materialkolor|sh\.calvin\.reorderable|io\.ktor|okio)(\.|$)')
ANDROID_COMPOSE = re.compile(r'androidx\.compose\.ui\.(res|viewinterop|tooling|text\.googlefonts|platform\.(LocalContext|LocalView|LocalConfiguration|ComposeView|AndroidUriHandler|ViewCompositionStrategy)|window\.DialogWindowProvider|graphics\.(asAndroid|asImageBitmap|toArgbX|nativeCanvas|asComposeRenderEffect|asComposePath)|input\.pointer\.(pointerInteropFilter|motionEventSpy))')
BODY = re.compile(r'\b(java|javax|android|okhttp3|retrofit2|coil|androidx\.media3)\.[a-z]\w*\.?\w*|\bR\.(?!string)\w+|\bBuildConfig\b|::class\.java|\bThread\b|\bRuntime\.getRuntime')
DECL = re.compile(r'^(?:@[\w.()" ,=:]+\s+)*(?:(?:public|private|internal|data|sealed|enum|open|abstract|inline|value|annotation|suspend|const|lateinit|operator|infix|fun(?= interface))\s+)*(?:class|object|interface|fun|val|var|typealias)\s+(?:<[^>]*>\s*)?(?:[\w<>?.]+\.)?(\w+)', re.M)

def strip(s):
    return re.sub(r'"(?:\\.|[^"\\\n])*"', '""', re.sub(r'//[^\n]*|/\*.*?\*/', '', s, flags=re.S))

def load(files):
    return {f: strip(open(f, encoding='utf-8').read()) for f in files}

app = load(f for f in subprocess.check_output(['git', 'ls-files', ROOT], text=True).split('\n') if f.endswith('.kt') and os.path.exists(f))
own_ios = load(f.replace('\\', '/') for f in glob.glob('ios/src/compat/**/*.kt', recursive=True) + glob.glob('ios/src/iosMain/**/*.kt', recursive=True))
package = lambda s: (re.search(r'^package\s+([\w.]+)', s, re.M) or ['', ''])[1]
compat = {package(s) + '.' + m[1] for s in own_ios.values() for m in DECL.finditer(s)}
compat_packages = {c.rsplit('.', 1)[0] for c in compat}
decl = collections.defaultdict(set)
for f, s in app.items():
    for m in DECL.finditer(s): decl[m[1]].add(f)
blocked, uses = {}, {}
for f, s in app.items():
    imports = re.findall(r'^import\s+([\w.*`]+)', s, re.M); why = set()
    body = re.sub(r'^(import|package).*$', '', s, flags=re.M)
    for i in imports:
        if i.startswith('com.alananasss.kittytune') : continue
        if i in compat or any(i.startswith(c + '.') for c in compat) or (i.endswith('.*') and i[:-2] in compat_packages): continue
        if not LIB.match(i) or ANDROID_COMPOSE.match(i): why.add(i)
    for m in BODY.finditer(body):
        if not any(m[0] == c or c.startswith(m[0] + '.') for c in compat): why.add('body ' + m[0])
    if why: blocked[f] = why
    names = {i for i in imports if i.startswith('com.alananasss')}
    near = {package(s)} | {i[:-2] for i in names if i.endswith('.*')}
    uses[f] = {g for w in set(re.findall(r'\b\w+\b', body)) & decl.keys() for g in decl[w]
               if g != f and (package(app[g]) in near or package(app[g]) + '.' + w in names)}

lines = lambda L: sum(app[f].count('\n') for f in L)
replaced = {f for f in app if any(package(app[f]) + '.' + m[1] in compat for m in DECL.finditer(app[f]) if m[0].lstrip().split()[0] not in ('private',))}
def closure(out):
    ok = set(app) - out - replaced; again = True
    while again:
        again = False
        for f in list(ok):
            if uses[f] - ok - replaced: ok.discard(f); again = True
    return ok

def write(ok):
    open('ios/ported.txt', 'w', newline='\n').write('# Android sources the iOS app compiles as they are. Written by tools/ios/port.py.\n' + ''.join(f[len(ROOT):] + '\n' for f in sorted(ok)))

failed, reasons = set(), {}
ok = closure(set(blocked)); print('tried', len(ok), lines(ok), flush=True)
for turn in range(int(sys.argv[1]) if len(sys.argv) > 1 else 8):
    write(ok)
    log = subprocess.run([os.path.abspath('gradlew.bat'), ':ios:compileKotlinIosArm64', '--console=plain'] if os.name == 'nt' else ['./gradlew', ':ios:compileKotlinIosArm64', '--console=plain'], capture_output=True, text=True, encoding='utf-8', errors='replace'); log = log.stdout + log.stderr
    errors = re.findall(r'^e: file:///\S*?/(app/src/main/java/\S+?|ios/\S+?):(\d+):\d+ (.*)$', log, re.M)
    new = {e[0] for e in errors if e[0] in app}
    for e in errors: reasons.setdefault(e[0], e[1] + ' ' + e[2][:140])
    if not errors: print('BUILD', 'OK' if 'BUILD SUCCESSFUL' in log else ascii(log[-1500:])); break
    if not new: print('iOS sources fail', errors[:8]); break
    # Only the root causes: a file which merely uses a failing one is dropped by the closure.
    failed |= new; ok = closure(set(blocked) | failed); print('turn', turn, 'dropped', len(new), 'left', len(ok), lines(ok), flush=True)
print('ported', len(ok), 'files', lines(ok), 'lines of', lines(app))
for f in sorted(failed, key=lambda f: -app[f].count('\n'))[:45]: print(app[f].count('\n'), f[len(ROOT) + 25:], '|', reasons.get(f))
# What to write next: the gain each missing type would bring if it were the last one missing.
c = collections.Counter(); alone = collections.Counter()
for f, w in blocked.items():
    for x in w: c[x] += 1
    if len(w) == 1: alone[next(iter(w))] += app[f].count('\n')
print('most missing', c.most_common(45)); print('only blocker (lines)', alone.most_common(25))
