import struct, sys
NL = chr(10)
ZERO = bytes([0])
ACC = {0x1:'public',0x2:'private',0x4:'protected',0x8:'static',0x10:'final',0x20:'synchronized',0x40:'volatile',0x80:'transient',0x100:'native',0x200:'interface',0x400:'abstract',0x2000:'annotation',0x4000:'enum',0x10000:'constructor'}
class Dex:
    def __init__(self, path):
        self.b = open(path,'rb').read()
        b = self.b
        h = struct.unpack_from('<12I', b, 56)
        (self.string_ids_size, self.string_ids_off, self.type_ids_size, self.type_ids_off,
         self.proto_ids_size, self.proto_ids_off, self.field_ids_size, self.field_ids_off,
         self.method_ids_size, self.method_ids_off, self.class_defs_size, self.class_defs_off) = h
        self.strings = [self._str_data(o) for o in struct.unpack_from('<%dI'%self.string_ids_size, b, self.string_ids_off)]
        self.types = [self.strings[i] for i in struct.unpack_from('<%dI'%self.type_ids_size, b, self.type_ids_off)]
        self.fields = []
        for i in range(self.field_ids_size):
            c,t,n = struct.unpack_from('<HHI', b, self.field_ids_off + i*8)
            self.fields.append((self.types[c], self.types[t], self.strings[n]))
        self.protos = []
        for i in range(self.proto_ids_size):
            shorty, ret, poff = struct.unpack_from('<III', b, self.proto_ids_off + i*12)
            params = []
            if poff:
                cnt = struct.unpack_from('<I', b, poff)[0]
                params = [self.types[struct.unpack_from('<H', b, poff+4+j*2)[0]] for j in range(cnt)]
            self.protos.append((self.types[ret], params))
        self.methods = []
        for i in range(self.method_ids_size):
            c,p,n = struct.unpack_from('<HHI', b, self.method_ids_off + i*8)
            self.methods.append((self.types[c], self.strings[n], self.proto(p)))
        self.classes = {}
        for i in range(self.class_defs_size):
            off = self.class_defs_off + i*32
            ci, af, sup, ioff, sfi, aoff, cdo, svo = struct.unpack_from('<8I', b, off)
            self.classes[self.types[ci]] = dict(access=af, super=self.types[sup] if sup != 0xFFFFFFFF else None, data_off=cdo)
        self._read_class_data()
    def _str_data(self, off):
        b = self.b
        size, pos = self._uleb128(off)
        end = b.index(ZERO, pos)
        return b[pos:end].decode('utf-8','replace')
    def _uleb128(self, off):
        b = self.b; result = 0; shift = 0
        while True:
            x = b[off]; off += 1
            result |= (x & 0x7f) << shift
            if not (x & 0x80): break
            shift += 7
        return result, off
    def proto(self, idx):
        ret, params = self.protos[idx]
        return '(' + ','.join(params) + ')' + ret
    def _read_class_data(self):
        for cname, meta in self.classes.items():
            ms = []; fs = []
            off = meta['data_off']
            if off:
                sf, off = self._uleb128(off)
                if_, off = self._uleb128(off)
                dm, off = self._uleb128(off)
                vm, off = self._uleb128(off)
                fidx = 0
                for _ in range(sf):
                    d, off = self._uleb128(off); af, off = self._uleb128(off)
                    fidx += d; fs.append((self.fields[fidx], af))
                fidx = 0
                for _ in range(if_):
                    d, off = self._uleb128(off); af, off = self._uleb128(off)
                    fidx += d; fs.append((self.fields[fidx], af))
                for n, cnt in (('direct', dm), ('virtual', vm)):
                    midx = 0
                    for _ in range(cnt):
                        d, off = self._uleb128(off); af, off = self._uleb128(off); co, off = self._uleb128(off)
                        midx += d; ms.append((self.methods[midx], af, n, co))
            meta['methods'] = ms; meta['fields'] = fs
def flags(a):
    return ' '.join(v for k,v in sorted(ACC.items()) if a & k)
def short(t):
    return t.replace('Lcom/qzkt/kotion/','~').replace('Ljava/lang/','jlang.').replace('Ljava/util/','jutil.').replace('Lkotlin/','kt.').replace('Lkotlinx/','ktx.')
def dump(path, filt=None):
    d = Dex(path)
    out = []
    for cname, meta in sorted(d.classes.items()):
        if filt and filt not in cname: continue
        out.append('CLASS %s [%s] extends %s' % (cname, flags(meta['access']), short(meta['super']) if meta['super'] else '-'))
        for (fc, ft, fn), af in meta['fields']:
            out.append('   FIELD %s %s %s' % (flags(af), short(ft), fn))
        for (mc, mn, mp), af, kind, co in meta['methods']:
            out.append('   METHOD %s %s %s' % (flags(af), short(mp), mn))
    return NL.join(out)
if __name__ == '__main__':
    print(dump(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None))