import numpy as np,math,re,sys
W=[];C=[]
for l in open('he/vocab.tsv',encoding='utf-8'):
    w,c=l.rstrip('\n').split('\t');W.append(w);C.append(int(c))
C=np.array(C); idx={w:i for i,w in enumerate(W)}
a=np.fromfile('he/all.ids',np.uint32)
V=len(W)
keep=C>=20
# bigram counts among kept words
b=(a[:-1].astype(np.uint64)*V+a[1:]); m=keep[a[:-1]]&keep[a[1:]]&(a[:-1]>1)&(a[1:]>1); b=b[m]; b.sort()
u,st=np.unique(b,return_index=True); n=np.diff(np.append(st,len(b)))
print('bigrams',len(u)); np.save('he/bi_u.npy',u); np.save('he/bi_n.npy',n)
def bi(x,y):
    i=idx.get(x);j=idx.get(y)
    if i is None or j is None: return 0
    k=np.uint64(i*V+j); p=np.searchsorted(u,k)
    return int(n[p]) if p<len(u) and u[p]==k else 0
glued=[]
for i in np.where(keep)[0]:
    w=W[i]
    if len(w)<4 or not re.fullmatch('[א-ת]+',w): continue
    best=max(((bi(w[:k],w[k:]),w[:k],w[k:]) for k in range(2,len(w)-1)),default=(0,))
    if best[0]>=8*C[i]: glued.append((int(C[i]),w,best))
glued.sort(reverse=True)
print(len(glued)); print([(w,c,b) for c,w,b in glued][:150]); print([w for c,w,b in glued][150::12][:200])
import pickle; pickle.dump({w for c,w,b in glued},open('he/glued.pkl','wb'))
