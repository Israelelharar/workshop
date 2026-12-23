# rare.py lang modeldir minsubs bits : words that are valid but not worth suggesting -> Bloom filter
import sys,re,pickle,math,struct,random
import numpy as np
lang,d,mn,bpw=sys.argv[1],sys.argv[2],int(sys.argv[3]),float(sys.argv[4]); he=lang=='he'
c={}
for l in open(f'{lang}/vocab.tsv',encoding='utf-8'):
    w,n=l.rstrip('\n').split('\t')
    if w[0]!='<': k=w if he else w.lower(); c[k]=c.get(k,0)+int(n)
wiki={}
if he:
    for l in open('wiki.tsv',encoding='utf-8'):
        w,n=l.rstrip('\n').split('\t'); wiki[w]=int(n)
lx={l.split('\t')[0].lower() for l in open(f'{d}/{lang}.txt',encoding='utf-8')}
cand={w for w,n in c.items() if n>=mn}|set(wiki)
if not he: cand|={l.split('\t')[0].lower() for l in open('hand/en_old.txt',encoding='utf-8')}
W=[l.split('\t')[0] for l in open(f'{lang}/vocab.tsv',encoding='utf-8')]
if he:
    idx={w:i for i,w in enumerate(W)}; V=len(W)
    u=np.load('he/bi_u.npy'); n=np.load('he/bi_n.npy')
    def bi(x,y):
        i=idx.get(x);j=idx.get(y)
        if i is None or j is None: return 0
        k=np.uint64(i*V+j); p=np.searchsorted(u,k)
        return int(n[p]) if p<len(u) and u[p]==k else 0
homo={'א':'עה','ע':'אה','ט':'ת','ת':'ט','כ':'קח','ק':'כ','ח':'כ','ס':'ש','ש':'ס'} if he else {}
letters=re.compile("[א-ת]+" if he else "[a-z]+"); badfin=re.compile('[ךםןףץ][א-ת]')
KEEP=set('לעסות הריבה יותיר שינים אתים לאומר זהוי'.split())
out=set(); drop=dict(form=0,glued=0,typo=0); ex=[]
for w in cand:
    if w in lx: continue
    if not letters.fullmatch(w) or len(w)<2 or len(w)>14 or re.search(r'(.)\1\1',w): drop['form']+=1; continue
    m=c.get(w,0); k=wiki.get(w,0)
    if he:
        if badfin.search(w) or w[-1] in 'כמנצ': drop['form']+=1; continue
        if k<20 and any((lambda b:b>=4*m)(bi(w[:i],w[i:])) for i in range(2,len(w)-1)): drop['glued']+=1; continue
        if k<20 and len(w)>=9 and any(w[:i] in lx and w[j:] in lx and w[i:j] in lx and bi(w[:i],w[i:j])>=20 and bi(w[i:j],w[j:])>=20 for i in range(2,len(w)-3) for j in range(i+2,len(w)-1)): drop['glued']+=1; continue
    if k<60 and len(w)>=3 and w not in KEEP:
        b=0
        for i in range(len(w)):
            for r in homo.get(w[i],''): 
                if r!='ה' or i==len(w)-1: b=max(b,c.get(w[:i]+r+w[i+1:],0))
            if i<len(w)-1: b=max(b,c.get(w[:i]+w[i+1]+w[i]+w[i+2:],0))
            b=max(b,c.get(w[:i]+w[i+1:],0)*.2, c.get(w[:i]+w[i]+w[i:],0)*.5)
        if b>1200*max(m,k/2,1): drop['typo']+=1; ex.append(w); continue
    out.add(w)
print(lang,'rare words',len(out),drop); random.seed(2); print(random.sample(ex,min(60,len(ex)))); print(random.sample(sorted(out),40))
M64=(1<<64)-1
def h(w):
    x=0xcbf29ce484222325
    for ch in w: x=((x^ord(ch))*0x100000001b3)&M64
    x^=x>>33; x=(x*0xff51afd7ed558ccd)&M64; x^=x>>33
    return x
bits=int(len(out)*bpw)//8*8; b=bytearray(bits//8); K=round(bpw*.69)
for w in out:
    x=h(w); a=x&0xffffffff; s=(x>>32)|1
    for i in range(K):
        p=((a+i*s)&0xffffffff)%bits; b[p>>3]|=1<<(p&7)
open(f'{d}/{lang}.rare','wb').write(struct.pack('>II',bits,K)+bytes(b)); print('bytes',len(b),'K',K)
