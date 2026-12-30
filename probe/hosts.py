"""Which allowed shows would a phone with Android 9 fail to reach? Its own list of trusted roots, and nothing newer than TLS 1.2."""
import json,re,subprocess,sys,collections,urllib.parse as U,html
from concurrent.futures import ThreadPoolExecutor as P
OLD,NEW='old.pem','/etc/ssl/certs/ca-certificates.crt'
def get(url,ca,tls,out='-',extra=()):
    r=subprocess.run(['curl','-sSL','--globoff','--max-time','25','--tls-max',tls,'--cacert',ca,'--capath','/nonexistent','-A','Mozilla/5.0 (Linux; Android 9)','-w','\n%{http_code} %{url_effective}','-o',out,*extra,'--',url],capture_output=True)
    return r.returncode,r.stdout,r.stderr.decode('utf8','replace').strip()
def chain(url):  # both ways; only a difference is the old phone's fault
    c,_,e=get(url,OLD,'1.2','/dev/null',('-r','0-1'))
    if c in(0,23): return 'ok',''
    n,_,_=get(url,NEW,'1.3','/dev/null',('-r','0-1'))
    return ('dead' if n not in(0,23) else 'OLD'),e
shows=json.load(open('allowlist.json')); shows=shows if isinstance(shows,list) else shows.get('podcasts') or shows.get('shows')
def feed(s):
    c,b,e=get(s['url'],OLD,'1.2')
    if c: 
        n,b,_=get(s['url'],NEW,'1.3')
        st='dead' if n else 'OLD'
    else: st='ok'
    t=b.decode('utf8','replace')
    a=[html.unescape(x) for x in re.findall(r'<enclosure[^>]*?url=["\']([^"\']+)',t)[:1]]
    i=[html.unescape(x) for x in re.findall(r'<itunes:image[^>]*?href=["\']([^"\']+)',t)[:1]]+([s['image']] if s.get('image') else [])
    return s,st,e,a,i
R=list(P(48).map(feed,shows)); out=[]
out.append('feeds '+str(collections.Counter(r[1] for r in R)))
for r in R:
    if r[1]=='OLD': out.append(f'FEED {r[0]["title"]} | {r[0]["url"]} | {r[2]}')
for kind,ix in(('audio',3),('image',4)):
    by=collections.defaultdict(list)
    for r in R:
        for u in r[ix]:
            h=U.urlparse(u).netloc
            if len(by[h])<(3 if kind=='audio' else 2): by[h].append((r[0]['title'],u))
    L=[(h,t,u) for h,v in by.items() for t,u in v]
    Q=list(P(48).map(lambda x:chain(x[2]),L))
    out.append(f'{kind} hosts {len(by)} '+str(collections.Counter(q[0] for q in Q)))
    out+= [f'{kind.upper()} {q[0]} {h} | {t} | {u[:200]} | {q[1]}' for (h,t,u),q in zip(L,Q) if q[0]!='ok']
open('result.txt','w').write('\n'.join(out)); print('\n'.join(out))
