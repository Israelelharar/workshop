import sys,re,html,collections
niq=re.compile('[\u0591-\u05bd\u05bf\u05c1\u05c2\u05c4\u05c5\u05c7]')
tr=str.maketrans({'\u05f4':'"','\u201d':'"','\u201c':'"','\u05f3':"'",'\u2019':"'",'`':"'",'\u05be':' '})
tok=re.compile(r"[א-ת]+(?:['\"][א-ת]+)*'?")
c=collections.Counter()
for l in sys.stdin.buffer:
    l=l.decode('utf-8','ignore')
    if l.startswith(('|','{|','!')) or '<' in l[:12]: continue
    l=html.unescape(html.unescape(l))
    l=l.replace("'''",'').replace("''",'').replace(']]','').replace('[[',''); l=re.sub(r'[^ |{}]*\|','',l)
    c.update(tok.findall(niq.sub('',l).translate(tr)))
with open('wiki.tsv','w',encoding='utf-8') as f:
    for w,n in c.most_common():
        if n<20: break
        f.write(f'{w}\t{n}\n')
print(sum(c.values()),len(c))
