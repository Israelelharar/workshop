import numpy as np,math,re,sys,pickle,struct
lang=sys.argv[1]; out=sys.argv[2]; NMAX=int(sys.argv[3]); B2=int(sys.argv[4]); B3=int(sys.argv[5])
F=20.0
he=lang=='he'
W=[];C=[]
for l in open(f'{lang}/vocab.tsv',encoding='utf-8'):
    w,c=l.rstrip('\n').split('\t');W.append(w);C.append(int(c))
C=np.array(C,np.int64)
ids=np.fromfile(f'{lang}/all.ids',np.uint32)
off=set(open(f'hand/{lang}_off.txt',encoding='utf-8').read().split())
def tiers(path,d):
    cur=0
    for l in open(path,encoding='utf-8'):
        if l.startswith('#'): cur=int(l.split()[1]); continue
        for w in l.split():
            for x in w.split('-'):
                if re.fullmatch(r"[א-ת]+(?:['\"][א-ת]+)*'?" if he else r"[A-Za-z]+(?:'[A-Za-z]+)*",x) and len(x)>1-(not he): d[x]=max(d.get(x,0),cur)
hand={}
if he: tiers('hand/he_tiers.txt',hand); tiers('hand/he_names.txt',hand)
else: tiers('hand/en_hand.txt',hand)
cnt={}
canon={}
if he:
    for w,c in zip(W,C):
        if w[0]!='<' and c>0: cnt[w]=int(c)
    wiki={}
    for l in open('wiki.tsv',encoding='utf-8'):
        w,c=l.rstrip('\n').split('\t'); wiki[w]=int(c)
    glued=pickle.load(open('he/glued.pkl','rb'))
    keepglued=set('הואשם מיהם לפניכן ליאת יפהיפה באלי הוכן אהאה לאחזר עלמה אומה לייד'.split())|set(hand)
    badfin=re.compile('[ךםןףץ][א-ת]')
    homo={'א':'עה','ע':'אה','ט':'ת','ת':'ט','כ':'קח','ק':'כ','ח':'כ','ס':'ש','ש':'ס'}
    miss=[]
    def ok(w,c):
        if w in hand: return True
        if len(w)<2 or badfin.search(w): return False
        if w[-1] in 'כמנצ': return False
        if '"' in w and (w[-2]!='"' or len(w)<4): return False   # gershayim stand before the last letter
        if w in glued and w not in keepglued: return False
        if re.search(r'(.)\1\1',w): return False
        wk=wiki.get(w,0)
        if len(w)>=3 and wk<25:
            r=cnt.get(w[::-1],0)
            if r>400*c: return False
        if len(w)>=4 and wk<30:
            for i in range(len(w)): # a letter too many
                if not (w[i] in 'אויה' and i>0 or i and w[i]==w[i-1]): continue
                b=cnt.get(w[:i]+w[i+1:],0)
                if b>800*c: miss.append((c,w,w[:i]+w[i+1:])); return False
            for i,ch in enumerate(w):
                for r in homo.get(ch,''):
                    if (r=='ה') and i!=len(w)-1: continue
                    b=cnt.get(w[:i]+r+w[i+1:],0)
                    if b>400*c: miss.append((c,w,w[:i]+r+w[i+1:])); return False
        return True
    MARK=set('קטגוריה קובץ ממוזער שמאל ימין מרכז טקסט הערה הערות ויקיפדיה ציטוט כותרת קישור קישורים חיצוניים שוליים ויקישיתוף ויקיציטוט ויקיטקסט ויקיספר קצרמר פורטל תבנית הפניה רווח גובה רוחב צבע'.split())
    base={w for w,c in cnt.items() if c>=30 and ok(w,c)}
    TW=sum(wiki.values()); TC=sum(cnt.values())
    # formal vocabulary: words common in Wikipedia but rare in subtitles, at a tenth of their Wikipedia rate
    extra={}
    for w,c in wiki.items():
        eq=int(c*TC/TW/6)
        eq=min(eq,1500)
        if w in MARK or w[1:] in MARK or re.match('ה?תש',w) and '"' in w: continue
        if eq>=45 and eq>cnt.get(w,0) and ok(w,max(1,cnt.get(w,0))) and len(w)<=12: extra[w]=eq
    print('subs words',len(base),'wiki raises',len(extra),'new from wiki',len([w for w in extra if w not in base]),'misspellings dropped',len(miss))
    print([m[1:] for m in sorted(miss,reverse=True)][:150])
    fr={w:cnt[w] for w in base}
    for w,c in extra.items(): fr[w]=max(fr.get(w,0),c)
    for w,c in hand.items(): fr[w]=max(fr.get(w,0),min(c,max(c//3,30*cnt.get(w,0))) if cnt.get(w,0)>40 else c)
    for w in off: fr.setdefault(w,40)
    canon={w:w for w in fr}
else:
    low={}; cap={}; 
    prev=np.concatenate([[0],ids[:-1]])
    mid=np.bincount(ids[prev!=0],minlength=len(W))
    form={}
    for w,c,m in zip(W,C,mid):
        if w[0]=='<': continue
        k=w.lower(); low[k]=low.get(k,0)+int(c)
        if w!=w.upper() or w=='I' or w.startswith("I'"): form.setdefault(k,{})[w]=int(m)
    old={}
    for l in open('hand/en_old.txt',encoding='utf-8'):
        w,f=l.rstrip('\n').split('\t'); old[w.lower()]=int(f)
    cmax=low['you']+0
    junk=set("chffffff alphahff apos lsn gruntlng tlhe leapinlar indistinctly flik didn doesn isn wasn couldn wouldn shouldn hadn hasn aren weren mightn ll ve im dont cant re iet gor".split())
    contr=set("c'mon what're why's when's how're where're where've what've who're why're there're y'all ma'am o'clock let's here's there's where's who's how's what's that's it's he's she's ain't who'll that'll there'll it'll what'll who'd that'd it'd there'd how'd why'd where'd what'd could've would've should've might've must've mustn't needn't shan't".split())
    fr={}
    def ok(k,c):
        if k in junk: return False
        if "'" in k:
            if k in contr: return True
            if re.search("'ii|^t'|^e'|''",k): return False
            if k in old: return True
            return c>=300 and not k.endswith("'s") and not k.endswith("'em") and k not in("don'tyou",)
        if len(k)==1 and k not in 'aiu': return False
        if 'ii' in k and k not in('hawaii','skiing','wii','ii','iii'): return False
        return True
    for k,c in low.items():
        o=old.get(k); eq=cmax*math.exp((o-255)/24.4) if o else 0
        v=max(c,eq*.7 if c<60 else 0)
        if not ok(k,c): continue
        if o is None and c<150: continue
        fr[k]=v
    for k,o in old.items():
        if k not in fr and k not in low and o>=20 and ok(k,0): fr[k]=cmax*math.exp((o-255)/24.4)*.7
    for w,c in hand.items(): k=w.lower(); fr[k]=max(fr.get(k,0),c)
    for w in off: fr.setdefault(w,40)
    for k in fr:
        f=form.get(k)
        if k in('i',"i'm","i've","i'll","i'd"): canon[k]='I'+k[1:]; continue
        if f and sum(f.values())>=25:
            b=max(f,key=f.get); canon[k]= b if (b==k or f[b]>=.8*sum(f.values())) else k
        else: canon[k]=k
    for w in hand:
        if w!=w.lower() and w.lower() not in ('word','excel','zoom','may','march','windows','amazon','galaxy','remote'): canon[w.lower()]=w
    print('capitalised',[canon[k] for k in sorted(fr,key=lambda k:-fr[k]) if canon[k]!=k][:150])
srt=sorted(fr,key=lambda w:(-fr[w],w))[:NMAX]
for w in list(hand)+list(off):
    k=w if he else w.lower()
    if k not in set(srt[-1:]) and k in fr and k not in canon: canon[k]=k
s=set(srt); srt+=[k for k in ({(w if he else w.lower()) for w in list(hand)+list(off)}) if k in fr and k not in s]
srt.sort(key=lambda w:(-fr[w],w))
cm=fr[srt[0]]
fv=[max(1,min(254,round(254+F*math.log(fr[w]/cm)))) for w in srt]
with open(f'{out}/{lang}.txt','w',encoding='utf-8') as o:
    for w,f in zip(srt,fv): o.write(f"{canon[w]}\t{f}{'!' if w in off else ''}\n")
print('lexicon',len(srt),'min count',fr[srt[-1]],'coverage of tokens',sum((cnt if he else low).get(w,0) for w in srt)/sum((cnt if he else low).values()))
# ---- language model over lexicon ids; 0xFFFE = sentence start, 0xFFFF = unknown (breaks the context)
N=len(srt); S=0xFFFE; X=0xFFFF; assert N<S
m={w:i for i,w in enumerate(srt)}
mp=np.full(len(W),X,np.uint32); mp[0]=S
for i,w in enumerate(W):
    if i>1:
        j=m.get(w if he else w.lower())
        if j is not None: mp[i]=j
a=mp[ids]
hid=np.zeros(65536,bool)
for w in off:
    if w in m: hid[m[w]]=True
u=np.bincount(a,minlength=65536).astype(np.float64)
Pf=np.exp((np.array(fv)-254)/F); Z=Pf.sum(); P1=np.zeros(65536); P1[:N]=Pf/Z
c1=u.copy()
D=.75
isw=np.zeros(65536,bool); isw[:N]=True
def grams(keys):
    keys.sort(); f=np.flatnonzero(np.concatenate([[True],keys[1:]!=keys[:-1]])); n=np.diff(np.append(f,len(keys))); return keys[f],n
x,y=a[:-1],a[1:]
ok2=(x!=X)&isw[y]
k2=(x[ok2].astype(np.uint64)<<np.uint64(16))|y[ok2]
g2,n2=grams(k2); del k2
v2=(g2>>np.uint64(16)).astype(np.int64); w2=(g2&np.uint64(0xffff)).astype(np.int64)
tot2=np.bincount(v2,weights=n2,minlength=65536); typ2=np.bincount(v2,minlength=65536)
p2=(n2-D)/tot2[v2]+D*typ2[v2]/tot2[v2]*P1[w2]
if he: # what people write in chats and rarely say in films: greetings, places (hand-written minimum probabilities)
    want=[]
    for l in open('hand/he_phrases.txt',encoding='utf-8'):
        a0,*r=l.split()
        for t in r:
            b0,p0=t.split(':')
            if a0 in m and b0 in m: want.append(((m[a0]<<16)|m[b0],float(p0)))
            else: print('phrase word missing',a0,b0)
    have={int(k):i for i,k in zip(np.searchsorted(g2,np.array([k for k,_ in want],np.uint64)),[k for k,_ in want]) if i<len(g2) and int(g2[i])==k}
    new=[(k,p) for k,p in want if k not in have]
    for k,p in want:
        if k in have: p2[have[k]]=max(p2[have[k]],p)
    if new:
        nk=np.array([k for k,_ in new],np.uint64); o=np.argsort(np.concatenate([g2,nk]),kind='stable')
        g2=np.concatenate([g2,nk])[o]; n2=np.concatenate([n2,np.full(len(new),1000)])[o]; p2=np.concatenate([p2,np.array([p for _,p in new])])[o]
        v2=(g2>>np.uint64(16)).astype(np.int64); w2=(g2&np.uint64(0xffff)).astype(np.int64)
    n2=n2.copy()
    for k,p in want: i=np.searchsorted(g2,np.uint64(k)); n2[i]=max(n2[i],10**6)
    s2=np.bincount(v2,weights=p2,minlength=65536); over=s2>.97; p2=np.where(over[v2],p2*.97/np.maximum(s2[v2],1e-9),p2)
gain=n2*np.log(p2/P1[w2]); gain[(n2<4)|(p2<P1[w2]*1.3)|hid[w2]]=-1
def cut(g,k):
    if (g>0).sum()<=k: return g>0
    t=np.partition(g,len(g)-k)[len(g)-k]; return g>max(t,0)
keep=cut(gain,B2)
kv,kw,kp=v2[keep],w2[keep],p2[keep]
sp=np.bincount(kv,weights=kp,minlength=65536); su=np.bincount(kv,weights=P1[kw],minlength=65536)
bow2=np.where(tot2>0,(1-sp)/(1-su),1.0)
kk2=g2[keep]
def P2m(v,w):
    k=(v.astype(np.uint64)<<np.uint64(16))|w.astype(np.uint64)
    p=np.searchsorted(kk2,k); p=np.minimum(p,len(kk2)-1); hit=kk2[p]==k
    return np.where(hit,kp[p],bow2[v]*P1[w])
z=a[2:];x,y=a[:-2],a[1:-1]
ok3=(x!=X)&isw[y]&isw[z]
k3=(x[ok3].astype(np.uint64)<<np.uint64(32))|(y[ok3].astype(np.uint64)<<np.uint64(16))|z[ok3]
g3,n3=grams(k3); del k3
ctx=(g3>>np.uint64(16)); fc=np.flatnonzero(np.concatenate([[True],ctx[1:]!=ctx[:-1]])); lens=np.diff(np.append(fc,len(ctx)))
tot3=np.repeat(np.add.reduceat(n3,fc),lens).astype(np.float64); typ3=np.repeat(lens,lens)
sel=n3>=5; g3s,n3s,t3,ty3=g3[sel],n3[sel],tot3[sel],typ3[sel]; 
v3=((g3s>>np.uint64(16))&np.uint64(0xffff)).astype(np.int64); w3=(g3s&np.uint64(0xffff)).astype(np.int64)
lo=P2m(v3,w3); p3=(n3s-D)/t3+D*ty3/t3*lo
if he: # the greetings again, as whole short messages: <start> + word
    pos={int(k):i for i,k in enumerate(g3s) if (int(k)>>32)==S} 
    addk=[];addp=[]
    for k,p in want:
        p=min(.85,1.6*p)
        kk=(S<<32)|k
        if kk in pos: p3[pos[kk]]=max(p3[pos[kk]],p); n3s[pos[kk]]=10**6
        else: addk.append(kk); addp.append(p)
    if addk:
        nk=np.array(addk,np.uint64); g3s=np.concatenate([g3s,nk]); o=np.argsort(g3s,kind='stable'); g3s=g3s[o]
        p3=np.concatenate([p3,addp])[o]; n3s=np.concatenate([n3s,np.full(len(addk),10**6)])[o]; t3=np.concatenate([t3,np.full(len(addk),1e6)])[o]
        v3=((g3s>>np.uint64(16))&np.uint64(0xffff)).astype(np.int64); w3=(g3s&np.uint64(0xffff)).astype(np.int64); lo=P2m(v3,w3)
    cx=(g3s>>np.uint64(16)); _,inv=np.unique(cx,return_inverse=True); s3=np.bincount(inv,weights=p3)[inv]; p3=np.where(s3>.97,p3*.97/s3,p3)
gain=n3s*np.log(p3/lo); gain[((p3<lo*1.25)&(n3s<10**6))|hid[w3]|(t3<15)]=-1
keep3=cut(gain,B3); q3,pp3,l3=g3s[keep3],p3[keep3],lo[keep3]
c3=(q3>>np.uint64(16)); f3=np.flatnonzero(np.concatenate([[True],c3[1:]!=c3[:-1]])); ln3=np.diff(np.append(f3,len(c3)))
bow3=(1-np.add.reduceat(pp3,f3))/(1-np.add.reduceat(l3,f3))
def q(p): return np.clip(np.round(-8*np.log(p)),0,255).astype(np.uint8)
def qb(b): return np.clip(np.round(-8*np.log(np.clip(b,1e-6,1)) ),0,255).astype(np.uint8)
def vi(a):
    b=bytearray()
    for x in a.tolist():
        while x>=128: b.append(x&127|128); x>>=7
        b.append(x)
    return bytes(b)
def delta(x,starts):
    x=x.astype(np.int64); d=np.diff(x,prepend=-1)-1; d[starts]=x[starts]; return d
def h(w):
    x=0
    for ch in w: x=(x*31+ord(ch))&0xffffffff
    return x
chk=0
for w in srt: chk=(chk*31+h(canon[w]))&0xffffffff
f2=np.flatnonzero(np.concatenate([[True],kv[1:]!=kv[:-1]])); ln2=np.diff(np.append(f2,len(kv)))
with open(f'{out}/{lang}.lm','wb') as o:
    parts=[]
    cs=c3[f3].astype(np.int64); 
    o.write(b'LM2\0'); o.write(struct.pack('>IIIII',chk,len(f2),len(kv),len(f3),len(q3)))
    o.write(vi(delta(kv[f2],np.array([0])))); o.write(vi(ln2)); o.write(qb(bow2[kv[f2]]).tobytes())
    o.write(vi(delta(kw,f2))); o.write(q(kp).tobytes())
    o.write(vi(delta(cs,np.array([0])))); o.write(vi(ln3)); o.write(qb(bow3).tobytes())
    o.write(vi(delta((q3&np.uint64(0xffff)),f3))); o.write(q(pp3).tobytes())
import os
print('lm: %d contexts %d pairs, %d 2-word contexts %d triples, %d bytes; words %d bytes'%(len(f2),len(kv),len(f3),len(q3),os.path.getsize(f'{out}/{lang}.lm'),os.path.getsize(f'{out}/{lang}.txt')))
for c in (['מה','תודה','אני','שבת','יום'] if he else ['how','thank','i','good']):
    s=kv==m[c]; o=np.argsort(-kp[s])[:6]; print(c,[(srt[i],round(float(p),3)) for i,p in zip(kw[s][o],kp[s][o])])
