"""Datos rapidos de un FBX binario sin abrir Unity ni Blender: triangulos, cajas, ejes y escala.
Uso: python fbxinfo.py <carpeta Modelos/Tripo>   (o rutas de .fbx sueltas)"""
import os, sys, struct, zlib, glob

def leer(path):
    d = open(path, 'rb').read()
    assert d[:20] == b'Kaydara FBX Binary  ', 'no es FBX binario'
    big = struct.unpack('<I', d[23:27])[0] >= 7500
    res = {'verts': [], 'polys': []}
    def nodo(o):
        if big: end, np_, _ = struct.unpack('<QQQ', d[o:o + 24]); o += 24
        else: end, np_, _ = struct.unpack('<III', d[o:o + 12]); o += 12
        if end == 0: return None, o
        nl = d[o]; name = d[o + 1:o + 1 + nl].decode(errors='replace'); o += 1 + nl
        props = []
        for _ in range(np_):
            t = chr(d[o]); o += 1
            if t in 'YCILFD':
                f = {'Y': '<h', 'C': '<?', 'I': '<i', 'L': '<q', 'F': '<f', 'D': '<d'}[t]; s = struct.calcsize(f)
                props.append(struct.unpack(f, d[o:o + s])[0]); o += s
            elif t in 'fdlib':
                n, enc, cl = struct.unpack('<III', d[o:o + 12]); o += 12; raw = d[o:o + cl]; o += cl
                if enc: raw = zlib.decompress(raw)
                props.append(struct.unpack('<%d%s' % (n, {'f': 'f', 'd': 'd', 'l': 'q', 'i': 'i', 'b': '?'}[t]), raw))
            elif t in 'SR':
                n = struct.unpack('<I', d[o:o + 4])[0]; o += 4; props.append(d[o:o + n]); o += n
        if name == 'Vertices' and props and isinstance(props[0], tuple): res['verts'].append(props[0])
        if name == 'PolygonVertexIndex' and props and isinstance(props[0], tuple): res['polys'].append(props[0])
        if name == 'P' and props and isinstance(props[0], bytes) and props[0] in (b'UnitScaleFactor', b'UpAxis', b'UpAxisSign', b'FrontAxis', b'FrontAxisSign', b'CoordAxis', b'CoordAxisSign'):
            res[props[0].decode()] = props[-1]
        while o < end:
            r, o2 = nodo(o)
            if r is None: o = o2; break
            o = o2
        return True, end
    o = 27
    while o < len(d) - 200:
        r, o = nodo(o)
        if r is None: break
    tris = 0
    for pv in res['polys']:
        n = 0
        for i in pv:
            n += 1
            if i < 0: tris += n - 2; n = 0
    v = [x for a in res['verts'] for x in a]
    caja = ([min(v[k::3]) for k in range(3)], [max(v[k::3]) for k in range(3)]) if v else None
    return dict(tris=tris, caja=caja, **{k: res.get(k) for k in ('UnitScaleFactor', 'UpAxis', 'UpAxisSign', 'FrontAxis', 'FrontAxisSign', 'CoordAxis', 'CoordAxisSign')})

if __name__ == '__main__':
    rutas = []
    for a in sys.argv[1:]:
        rutas += sorted(glob.glob(os.path.join(a, '*', '*.fbx'))) if os.path.isdir(a) else [a]
    for p in rutas:
        r = leer(p); c = r['caja']
        print(f"{os.path.basename(os.path.dirname(p)):20s} tris={r['tris']:7d} unit={r['UnitScaleFactor']} up={r['UpAxis']}{'+' if r['UpAxisSign']==1 else '-'} front={r['FrontAxis']} coord={r['CoordAxis']} "
              f"min={[round(x, 3) for x in c[0]]} max={[round(x, 3) for x in c[1]]}")
