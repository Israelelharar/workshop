import pickle,sys,numpy as np,glob
lang=sys.argv[1]
voc={};cnt=[]
maps=[]
for p in range(3):
    v=pickle.load(open(f'{lang}/x.voc{p}','rb'))
    m=np.zeros(len(v),np.uint32)
    for w,i in v.items():
        j=voc.get(w)
        if j is None: j=voc[w]=len(voc)
        m[i]=j
    maps.append(m)
tot=np.zeros(len(voc),np.int64)
o=open(f'{lang}/all.ids','wb')
for p in range(3):
    a=np.fromfile(f'{lang}/x.ids{p}',np.uint32); a=maps[p][a]; tot+=np.bincount(a,minlength=len(voc)); a.tofile(o)
words=[None]*len(voc)
for w,i in voc.items(): words[i]=w
with open(f'{lang}/vocab.tsv','w',encoding='utf-8') as f:
    for w,c in zip(words,tot): f.write(f'{w}\t{c}\n')
print(lang,len(voc),tot.sum())
