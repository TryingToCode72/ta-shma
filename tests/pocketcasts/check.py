#!/usr/bin/env python3
"""Compares the app's saved data with what an import must give. Usage: check.py <expect.json> <dir with shared_prefs xml>"""
import json, os, sys
import xml.etree.ElementTree as ET

want, d = json.load(open(sys.argv[1])), sys.argv[2]


def prefs(name):
    f, out = os.path.join(d, name + '.xml'), {}
    if os.path.exists(f):
        for x in ET.parse(f).getroot():
            out[x.get('name')] = [s.text for s in x] if x.tag == 'set' else x.text if x.tag == 'string' else x.get('value')
    return out


main, prog, lib = prefs('kosherpods'), prefs('kosherpods_progress'), prefs('kosherpods_library')
urls = lambda k: [e['a'] for e in json.loads(lib.get(k, '[]'))]
per = lambda what, f: {k[5:-len(what) - 1]: f(v) for k, v in lib.items() if k.startswith('show:') and k.endswith(':' + what)}
lists = json.loads(lib.get('playlists', '[]'))
got = {
    'mine': sorted(main.get('mine', [])),
    'places': {k[2:]: int(v) for k, v in prog.items() if k.startswith('p:')},
    'done': sorted(k[5:] for k, v in prog.items() if k.startswith('done:') and v == 'true'),
    'saved': sorted(urls('saved')), 'queue': urls('queue'), 'history': urls('history'),
    'playlist': [lists[0]['n'], urls('pl:' + lists[0]['id'])] if len(lists) == 1 else lists,
    'speed': per('speed', float), 'intro': per('intro', int), 'outro': per('outro', int),
}
bad = 0
for k in want:
    ok = got[k] == want[k]
    bad += not ok
    print('ok  ' if ok else 'FAIL', k, '' if ok else '\n   want %s\n   got  %s' % (json.dumps(want[k]), json.dumps(got[k])))
if 'example.com' in json.dumps([got, lib]): bad += 1; print('FAIL something of the show that is not allowed came over')
sys.exit(bad > 0)
