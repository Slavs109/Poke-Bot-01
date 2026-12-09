#!/usr/bin/env bash
UA='Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36'
while read -r url; do
  [ -z "$url" ] && continue
  code=$(curl -sL -m 30 --compressed -A "$UA" -H 'Accept: text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8' -H 'Accept-Language: en-US,en;q=0.9' -o /tmp/b -w '%{http_code} %{url_effective} %{size_download}' "$url")
  echo "##### $code :: $url"
  python3 - <<'PY'
import re
b=open('/tmp/b',encoding='utf-8',errors='replace').read()
t=re.search(r'<title>(.*?)</title>',b,re.S); print('  title:',t.group(1).strip()[:120] if t else None)
for m in ['data-pid=','product-tile','strike-through','"list"','class="value"','Original Price','Total Savings','compare_at','compareAt','"listPrice"','"salePrice"','__NEXT_DATA__','application/ld+json','"@type":"Product"','"@type": "Product"','data-tile-','"price"']:
    c=b.count(m)
    if c: print('  ',m,c)
for anchor in ['Original Price','data-pid=','"compareAtPrice','"listPrice"','strike-through']:
    i=b.find(anchor)
    if i>=0:
        print('  SNIP['+anchor+']:',re.sub(r'\s+',' ',b[max(0,i-1200):i+1500]))
        break
PY
done <<'URLS'
https://www.bootbarn.com/brands/ariat/mens-ariat-sale/
https://www.bootbarn.com/mens-clearance/
https://www.sheplers.com/mens-clearance/
https://www.sheplers.com/sale/
https://www.ariat.com/sale?sz=48
https://www.ralphlauren.com/men-sale
https://www.tecovas.com/shop/sale
https://www.tecovas.com/shop/mens
https://www.buckle.com/sale
https://www.buckle.com/men/sale/
https://www.ae.com/us/en/c/men/clearance/clrmens
URLS
