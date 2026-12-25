"""config/names.csv from Mulberry's symbol list (same serial, other build): each
name moved by the address shift found in stage 2, kept only where a function of
the same size starts there. Local use only."""
import csv, json, re
SH=[(0x100230,0x13AB40,0),(0x13AFA0,0x1D9690,0x40),(0x1D96C0,0x1DC5C0,0x70),(0x1E44D0,0x1E4BA0,0x170),(0x1E8B70,0x213320,0x1A0),(0x2133A0,0x21C6E0,0x1C0)]
db=json.load(open('games/kuon/build/functions.json'))['functions']
size={f['addr']:f['end']-f['addr'] for f in db}
out={};near=0
for l in open('mulberry/symbol_addrs.txt',encoding='utf-8'):
    m=re.match(r'([A-Za-z_]\w*)\s*=\s*0x([0-9A-Fa-f]+);.*?size:0x([0-9A-Fa-f]+)',l)
    if not m or m[1].startswith(('func_','D_')): continue
    a,n=int(m[2],16),int(m[3],16)
    for lo,hi,s in SH:
        if lo<=a<=hi or lo<=a+s<=hi:
            t=a+s
            if t in size:
                if (size[t]+7)//8==(n+7)//8: out.setdefault(t,m[1])
                else: near+=1
            break
seen=set()
import os
with open('games/kuon/config/names.csv','w',newline='',encoding='utf-8') as h:
    w=csv.writer(h); w.writerow(['address','name','source'])
    for a in sorted(out):
        n=out[a]
        if n in seen: n='%s_%X'%(n,a)
        seen.add(n); w.writerow(['0x%08X'%a,n,'Mulberry symbol list, shifted, same size'])
print(len(out),'names; different size, left out:',near)
print([ (hex(a),n) for a,n in out.items() if n in('sceGsSyncPath','InitSystemCallTableAddress','main','sceSifInitRpc')])
