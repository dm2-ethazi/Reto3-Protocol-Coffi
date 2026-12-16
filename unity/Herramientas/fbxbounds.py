import struct, zlib, sys
def read(path):
    d=open(path,'rb').read()
    assert d[:20]==b'Kaydara FBX Binary  ', 'not binary'
    ver=struct.unpack('<I',d[23:27])[0]; big=ver>=7500
    res={}
    def node(o,path):
        if big: end,np,pl=struct.unpack('<QQQ',d[o:o+24]); o+=24
        else: end,np,pl=struct.unpack('<III',d[o:o+12]); o+=12
        if end==0: return None,o
        nl=d[o]; name=d[o+1:o+1+nl].decode(); o+=1+nl
        props=[]
        for _ in range(np):
            t=chr(d[o]); o+=1
            if t in 'YCILFD':
                f={'Y':'<h','C':'<?','I':'<i','L':'<q','F':'<f','D':'<d'}[t]; s=struct.calcsize(f)
                props.append(struct.unpack(f,d[o:o+s])[0]); o+=s
            elif t in 'fdlib':
                n,enc,cl=struct.unpack('<III',d[o:o+12]); o+=12; raw=d[o:o+cl]; o+=cl
                if enc: raw=zlib.decompress(raw)
                f={'f':'f','d':'d','l':'q','i':'i','b':'?'}[t]
                props.append(struct.unpack('<%d%s'%(n,f),raw))
            elif t in 'SR':
                n=struct.unpack('<I',d[o:o+4])[0]; o+=4; props.append(d[o:o+n]); o+=n
        p=path+'/'+name
        if name=='Vertices' and props and isinstance(props[0],tuple): res.setdefault('verts',[]).append(props[0])
        if name=='P' and props and props[0] in (b'UnitScaleFactor',b'UpAxis'): res[props[0].decode()]=props[-1]
        while o<end:
            r,o2=node(o,p)
            if r is None: o=o2; break
            o=o2
        return True,end
    o=27
    while o<len(d)-200:
        r,o=node(o,'')
        if r is None: break
    return res
for p in sys.argv[1:]:
    r=read(p); v=[x for arr in r.get('verts',[]) for x in [arr]]
    mn=[1e9]*3; mx=[-1e9]*3
    for arr in r.get('verts',[]):
        for i in range(0,len(arr),3):
            for k in range(3):
                mn[k]=min(mn[k],arr[i+k]); mx[k]=max(mx[k],arr[i+k])
    print(p.split('/')[-1], 'unit',r.get('UnitScaleFactor'),'up',r.get('UpAxis'),'min',[round(x,3) for x in mn],'max',[round(x,3) for x in mx])
