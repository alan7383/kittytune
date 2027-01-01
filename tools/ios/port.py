"""Finds which Android sources the iOS module can compile, and writes ios/ported.txt.

A file is tried when every type it imports exists on iOS (library or compat layer) and every app file it
uses is tried too; the compiler then drops the ones that still fail. Prints what blocks the rest.
"""
import collections, glob, os, re, subprocess, sys, textwrap
ROOT = 'app/src/main/java/'
LIB = re.compile(r'(kotlin|androidx\.(graphics\.shapes|room)|kotlinx\.(coroutines|serialization|collections\.immutable)|androidx\.compose\.(runtime|foundation|animation|material3|ui|material\.icons)|androidx\.(lifecycle|navigation|navigationevent)|com\.materialkolor|sh\.calvin\.reorderable|io\.ktor|androidx\.annotation|androidx\.collection|com\.mocharealm\.accompanist|okio|com\.mikepenz\.aboutlibraries)(\.|$)')
ANDROID_COMPOSE = re.compile(r'androidx\.compose\.ui\.(res\.(?!stringResource|pluralStringResource|painterResource|vectorResource)|viewinterop|tooling|text\.googlefonts|platform\.(LocalContext|LocalView|LocalConfiguration|ComposeView|AndroidUriHandler|ViewCompositionStrategy)|window\.DialogWindowProvider|graphics\.(asAndroid|asImageBitmap|toArgbX|asComposeRenderEffect|asComposePath)|input\.pointer\.(pointerInteropFilter|motionEventSpy))')
BODY = re.compile(r'\b(java|javax|android|okhttp3|retrofit2|coil|androidx\.media3)\.(?!resource\b)[a-z]\w*\.?\w*|\bR\.(?:id|layout|color|style|xml|dimen)\b')
DECL = re.compile(r'^(?:@[\w.()" ,=:]+\s+)*(?:(?:public|private|internal|data|sealed|enum|open|abstract|inline|value|annotation|suspend|const|lateinit|operator|infix|fun(?= interface))\s+)*(?:class|object|interface|fun|val|var|typealias)\s+(?:<[^>]*>\s*)?(?:[\w<>?.]+\.)?(\w+)', re.M)

def strip(s):
    # Some files are indented as a whole.
    s = textwrap.dedent(s)
    return re.sub(r'"(?:\\.|[^"\\\n])*"', '""', re.sub(r'//[^\n]*|/\*.*?\*/', '', s, flags=re.S))

def load(files):
    return {f: strip(open(f, encoding='utf-8').read()) for f in files}

app = load(f for f in subprocess.check_output(['git', 'ls-files', ROOT], text=True).split('\n') if f.endswith('.kt') and os.path.exists(f))
MODULES = load(f.replace('\\', '/') for m in ('innertube', 'lrclib', 'kugou', 'shazamkit') for f in glob.glob(m + '/src/main/**/*.kt', recursive=True))
own_ios = load(f.replace('\\', '/') for f in glob.glob('ios/src/compat/**/*.kt', recursive=True) + glob.glob('ios/src/iosMain/**/*.kt', recursive=True))
package = lambda s: (re.search(r'^package\s+([\w.]+)', s, re.M) or ['', ''])[1]
compat = {package(s) + '.' + m[1] for s in [*own_ios.values(), *MODULES.values()] for m in DECL.finditer(s)}
compat |= {'android.webkit.JavascriptInterface', 'java.classLoader', 'java.fields.getOrNull', 'java.getResourceAsStream'}  # rewritten by adapt(), or members of java.lang.Class
compat_packages = {c.rsplit('.', 1)[0] for c in compat}
decl = collections.defaultdict(set)
for f, s in app.items():
    # A private declaration can only be meant inside its own file.
    for m in DECL.finditer(s):
        if not re.search(r'\bprivate\b', m[0]): decl[m[1]].add(f)
blocked, uses = {}, {}
LEFT_OUT = re.compile(r'/(ui/widget/[^/]+|ui/alarm/.+|data/alarm/.+|audio/usb/UsbBitPerfectController\.kt)$')  # home screen widgets and alarms, which iOS does not have
for f, s in app.items():
    imports = re.findall(r'^import\s+([\w.*`]+)', s, re.M); why = set()
    body = re.sub(r'^(import|package).*$', '', s, flags=re.M)
    for i in imports:
        if i.startswith('com.alananasss.kittytune') : continue
        if i in compat or any(i.startswith(c + '.') for c in compat) or (i.endswith('.*') and i[:-2] in compat_packages): continue
        if not LIB.match(i) or ANDROID_COMPOSE.match(i): why.add(i)
    for m in BODY.finditer(body):
        if not any(m[0] == c or c.startswith(m[0] + '.') for c in compat): why.add('body ' + m[0])
    if LEFT_OUT.search(f): why.add('left out')
    if why: blocked[f] = why
    names = {i for i in imports if i.startswith('com.alananasss')}
    near = {package(s)} | {i[:-2] for i in names if i.endswith('.*')}
    # A name may also be written in full, without an import.
    full = {m[1] for m in re.finditer(r'\b(com\.alananasss\.kittytune(?:\.[a-z_]\w*)*\.\w+)', body)}
    names |= full
    uses[f] = {g for w in set(re.findall(r'\b\w+\b', body)) & decl.keys() for g in decl[w]
               if g != f and (package(app[g]) in near or package(app[g]) + '.' + w in names)}

# port.py why File.kt: the files without iOS types it waits for, directly or not, nearest first.
if sys.argv[1:2] == ['why']:
    replaced = {f for f in app if any(package(app[f]) + '.' + m[1] in compat for m in DECL.finditer(app[f]) if m[0].split()[0] != 'private')}
    for name in sys.argv[2:]:
        start = [f for f in app if f.endswith('/' + name)][0]; seen, row = {start: None}, [start]
        for f in row:
            if f in blocked:
                path, g = [], f
                while g: path.append(os.path.basename(g)[:-3]); g = seen[g]
                print(' < '.join(path[:6]), sorted(blocked[f])); continue
            for g in sorted(uses[f] - replaced - seen.keys()): seen[g] = f; row.append(g)
    sys.exit()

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
if len(sys.argv) > 1 and sys.argv[1] == '0': write(ok)
for turn in range(int(sys.argv[1]) if len(sys.argv) > 1 else 8):
    write(ok)
    log = subprocess.run([os.path.abspath('gradlew.bat'), ':ios:compileKotlinIosArm64', '--console=plain'] if os.name == 'nt' else ['./gradlew', ':ios:compileKotlinIosArm64', '--console=plain'], capture_output=True, text=True, encoding='utf-8', errors='replace'); log = log.stdout + log.stderr
    errors = re.findall(r'^e: (?:\[ksp\] )?file:///\S*?/(ios/\S+?):(\d+):\d+ (.*)$', log, re.M)
    errors = [(e[0].replace('ios/build/ported/', ROOT),) + e[1:] for e in errors]
    new = {e[0] for e in errors if e[0] in app}
    for e in errors: reasons.setdefault(e[0], e[1] + ' ' + e[2][:140])
    if not errors: print('BUILD', 'OK' if 'BUILD SUCCESSFUL' in log else re.findall(r'^e: .*', log, re.M)[:5]); break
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
# Files the most others wait for, with what each lacks: solving these first unlocks the graph.
waiting = collections.Counter()
for f in set(app) - ok - replaced:
    seen, todo = set(), [f]
    while todo:
        for g in uses[todo.pop()] - ok - replaced - seen: seen.add(g); todo.append(g)
    for g in seen: waiting[g] += 1
print('HUBS')
for f, n in waiting.most_common(400):
    if f in blocked or f in failed: print(n, f[len(ROOT) + 25:], sorted(blocked.get(f, [])) or reasons.get(f))
print('most missing', c.most_common(45)); print('only blocker (lines)', alone.most_common(25))
