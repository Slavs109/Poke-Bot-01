import re, sys
sys.path.insert(0,'tools')
from probe_detail import get
def snip(b,a,before=300,after=1500):
    i=b.find(a)
    return re.sub(r'\s+',' ',b[max(0,i-before):i+after]) if i>=0 else None
for u,anchors in [
 ('https://www.ariat.com/sale?sz=48',['strike-through','class="sales']),
 ('https://www.tecovas.com/shop/sale',['riginal','line-through','compare','"offers"']),
 ('https://www.buckle.com/sale',['"@type":"Product"','regular','was-price','strike']),
 ('https://www.ralphlauren.com/men-sale',['product-tile','lowblack','strike','"price"']),
 ('https://www.bootbarn.com/sale/?sz=96',['Original Price']),
 ('https://www.bootbarn.com/mens-sale/',['Original Price']),
 ('https://www.levi.com/US/en_US/sale/mens-sale/c/levi_clothing_men_sale',['price']),
]:
    s,f,b=get(u)
    print(f"\n##### {s} {u} -> {f} len={len(b)} tiles={b.count('data-pid=')} op={b.count('Original Price')}")
    for a in anchors:
        x=snip(b,a)
        if x: print('  SNIP['+a+']:',x[:1800])
