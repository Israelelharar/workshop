# tokenises the corpus: clean 100-line blocks -> uint32 ids (0 = sentence break), one vocab per worker; held-out windows as text
import sys,re,gzip,array,subprocess,pickle
lang,part,out=sys.argv[1],int(sys.argv[2]),sys.argv[3]
GZ,LEX,TOTAL=sys.argv[4],sys.argv[5],int(sys.argv[6])
he=lang=='he'
lex={}
for l in open(LEX,encoding='utf-8'):
    w,f=l.rstrip('\n').split('\t');lex[w.lower()]=int(f)
lo,hi=TOTAL*part//3,TOTAL*(part+1)//3
wins=[(int(TOTAL*(k+.5)/10),k%2) for k in range(10)]   # 0 = dev, 1 = test
W,M=60000,30000
niq=re.compile('[\u0591-\u05bd\u05bf\u05c1\u05c2\u05c4\u05c5\u05c7\u200e\u200f\u202a-\u202e]')
tr=str.maketrans({'\u05f4':'"','\u201d':'"','\u201c':'"','\u05f3':"'",'\u2019':"'",'\u2018':"'",'`':"'",'\u00b4':"'",'\u05be':' '})
tag=re.compile(r'<[^>]*>|\{[^}]*\}|\[[^\]]*\]|\([^)]*\)')
split=re.compile(r'[.!?:;\n]+|\.\.+')
tok=re.compile(r"[א-ת]+(?:['\"][א-ת]+)*'?|[0-9A-Za-z]+" if he else r"[A-Za-z]+(?:'[A-Za-z]+)*|[0-9א-ת]+")
own=re.compile(r"^[א-ת]" if he else r"^[A-Za-z]")
badfin=re.compile('[ךםןףץ][א-ת]')
vocab={'<s>':0,'<x>':1}; ids=array.array('I'); held=[open(f'{out}.dev{part}','w',encoding='utf-8'),open(f'{out}.test{part}','w',encoding='utf-8')]
seen=set(); st=dict(lines=0,badblock=0,dup=0,kept=0,sent=0,words=0)
def where(n):
    for s,k in wins:
        if s<=n<s+W: return k
        if s-M<=n<s+W+M: return -1
    return 2
def block(lines,n0):
    sents=[];bad=tot=hit=0
    for l in lines:
        l=niq.sub('',l).translate(tr) if he else l.translate(tr)
        l=tag.sub(' ',l).strip()
        if not l: continue
        ss=[]
        for ch in split.split(l):
            ws=tok.findall(ch)
            if not ws: continue
            ss.append(ws)
            for w in ws:
                if own.match(w):
                    tot+=1
                    if he and badfin.search(w): bad+=1
                    if lex.get(w.lower(),0)>=60: hit+=1
        if ss: sents.append((l,ss))
    if tot<20 or bad>tot*.03 or hit<tot*(.80 if he else .88): st['badblock']+=1; return
    wh=where(n0)
    if wh==-1: return
    if wh<2:
        for l,_ in sents: held[wh].write(l+'\n')
        return
    for l,ss in sents:
        nw=sum(map(len,ss))
        if nw>=4:
            h=hash(tuple(map(tuple,ss)))
            if h in seen: st['dup']+=1; continue
            seen.add(h)
            if len(seen)>1500000: seen.clear()
        st['kept']+=1
        for ws in ss:
            ids.append(0)
            for w in ws:
                if not own.match(w): ids.append(1); continue
                if he and w.endswith("'") and w[:-1] in lex and w not in lex: w=w[:-1]
                i=vocab.get(w)
                if i is None: i=vocab[w]=len(vocab)
                ids.append(i); st['words']+=1
p=subprocess.Popen(f"zcat {GZ} 2>/dev/null",shell=True,stdout=subprocess.PIPE,bufsize=1<<22)
buf=[];n=0
for raw in p.stdout:
    if n>=hi: break
    if n>=lo:
        buf.append(raw.decode('utf-8','ignore'))
        if len(buf)==100: block(buf,n-99); buf=[]
        st['lines']+=1
    n+=1
if buf: block(buf,n-len(buf))
p.kill()
ids.tofile(open(f'{out}.ids{part}','wb'))
pickle.dump(vocab,open(f'{out}.voc{part}','wb'))
print(lang,part,st,len(vocab),flush=True)
