import re, sys, json, urllib.request, gzip
UA='Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36'
def get(u, accept='*/*'):
    r=urllib.request.Request(u,headers={'User-Agent':UA,'Accept':accept,'Accept-Language':'en-US,en;q=0.9','Accept-Encoding':'gzip'})
    try:
        with urllib.request.urlopen(r,timeout=30) as resp:
            b=resp.read()
            if resp.headers.get('Content-Encoding')=='gzip': b=gzip.decompress(b)
            return resp.status, resp.geturl(), b.decode('utf-8','replace')
    except urllib.error.HTTPError as e:
        return e.code, u, e.read()[:2000].decode('utf-8','replace')
    except Exception as e:
        return 0, u, repr(e)
def show(u, markers, snip=None, n=3, w=700):
    s,f,b=get(u)
    print(f"\n##### {s} {u} -> {f} len={len(b)}")
    print('  markers:', {m:len(re.findall(m,b)) for m in markers})
    if snip:
        for m in list(re.finditer(snip,b))[:n]:
            print('  SNIP:', re.sub(r'\s+',' ',b[m.start():m.start()+w]))
mk=['product-tile','data-pid','strike-through','class="sales','application/ld\\+json','__NEXT_DATA__','"price"','compare','"listPrice"','"salePrice"']
for u in sys.argv[1:]:
    show(u, mk, r'product-tile|data-pid=|"listPrice"|compareAt|compare_at', 2, 900)
