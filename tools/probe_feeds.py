import re, sys
sys.path.insert(0,'tools')
from probe_detail import get
for u in ['https://slickdeals.net/newsearch.php?searchin=first&rss=1&q=Ariat','https://www.dealnews.com/c202/Clothing-Accessories/Mens-Clothing/?rss=1','https://bensbargains.com/rss/','https://api.pullpush.io/reddit/search/submission/?subreddit=frugalmalefashion&size=5','https://lemmy.world/api/v3/post/list?community_name=frugalmalefashion&sort=New&limit=5','https://www.lucchese.com/collections/sale/products.json?limit=3','https://www.reddit.com/r/frugalmalefashion/new.json?limit=5']:
    s,f,b=get(u)
    print(f"\n##### {s} {u} len={len(b)}")
    i=b.find('<item>'); print(re.sub(r'\s+',' ',b[i:i+2500] if i>=0 else b[:1500]))
