#!/usr/bin/env python3
"""What fills the app's memory, from Kotlin/Native's own dump: tools/ios/memory.py FILE"""
import array
import collections
import struct
import sys

data = open(sys.argv[1], 'rb').read()
at = data.index(b'\0') + 3
types, objects, roots = {}, {}, set()


def text():
    global at
    end = data.index(b'\0', at)
    found = data[at:end].decode(errors='replace')
    at = end + 1
    return found


def read(form):
    global at
    found = struct.unpack_from('<' + form, data, at)
    at += struct.calcsize('<' + form)
    return found


while at < len(data):
    tag, = read('B')
    if tag == 1:
        me, flags, _ = read('QBQ')
        name = text() + '.' + text()
        if flags & 1:
            read('I')
            if flags & 2:
                read('B')
            types[me] = (name, None if flags & 4 else ())
        else:
            _, count = read('II')
            types[me] = (name, read(f'{count}I'))
            if flags & 2:
                for _ in range(read('I')[0]):
                    read('IB')
                    text()
    elif tag == 2:
        me, kind, size = read('QQI')
        objects[me] = (kind, at, size)
        at += size
    elif tag == 3:
        me, kind, _, size = read('QQII')
        objects[me] = (kind, at, size)
        at += size
    elif tag == 4:
        read('QQQ')
    elif tag == 5:
        read('Q')
    elif tag == 6:
        roots.add(read('BQ')[1])
    elif tag == 7:
        roots.add(read('QBQ')[2])
    else:
        sys.exit(f'Unknown record {tag} at {at}')


def points(me):
    kind, start, size = objects[me]
    where = types[kind][1]
    if where is None:
        return array.array('Q', data[start:start + size // 8 * 8])
    return [struct.unpack_from('<Q', data, start + o)[0] for o in where]


parent = {r: 0 for r in roots if r in objects}
queue = collections.deque(parent)
while queue:
    me = queue.popleft()
    for to in points(me):
        if to in objects and to not in parent:
            parent[to] = me
            queue.append(to)


def table(title, ids):
    count, size = collections.Counter(), collections.Counter()
    for me in ids:
        kind, _, n = objects[me]
        count[types[kind][0]] += 1
        size[types[kind][0]] += n + 16
    print(f'--- {title}: {sum(count.values())} objects, {sum(size.values()) / 1e6:.0f} MB')
    for name, n in size.most_common(25):
        print(f'{n / 1e6:8.1f} MB {count[name]:9d}  {name}')


table('in use', parent)
table('thrown away, not yet cleaned', (o for o in objects if o not in parent))

# Each object's weight goes to everything on its shortest way from a root: a cheap stand-in for a dominator tree.
weight = {o: objects[o][2] + 16 for o in parent}
for me in reversed(list(parent)):
    if parent[me]:
        weight[parent[me]] += weight[me]
held = collections.Counter()
for me in parent:
    up = parent[me]
    mine = types[objects[me][0]][0]
    if not up or types[objects[up][0]][0] != mine:
        held[mine] += weight[me]
print('--- held through')
for name, n in held.most_common(45):
    print(f'{n / 1e6:8.1f} MB  {name}')
print('--- the largest, and who holds them')
for me in sorted(parent, key=lambda o: -objects[o][2])[:25]:
    way, up = [], me
    while up and len(way) < 12:
        way.append(types[objects[up][0]][0].split('.')[-1])
        up = parent[up]
    print(f'{objects[me][2] / 1e6:8.1f} MB  ' + ' < '.join(way))
