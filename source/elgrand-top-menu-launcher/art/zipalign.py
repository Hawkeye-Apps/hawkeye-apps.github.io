import sys, zipfile
src, dst = sys.argv[1], sys.argv[2]
zin = zipfile.ZipFile(src)
with zipfile.ZipFile(dst, 'w') as zout:
    for info in zin.infolist():
        data = zin.read(info.filename)
        ni = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        ni.compress_type = info.compress_type; ni.external_attr = info.external_attr; ni.extra = b''
        if ni.compress_type == zipfile.ZIP_STORED:
            off = zout.fp.tell() + 30 + len(ni.filename.encode('utf-8'))
            ni.extra = b'\0' * ((4 - off % 4) % 4)
        zout.writestr(ni, data)
z = zipfile.ZipFile(dst)
for i in z.infolist():
    if i.compress_type == zipfile.ZIP_STORED:
        assert (i.header_offset + 30 + len(i.filename.encode()) + len(i.extra)) % 4 == 0, i.filename
print("aligned ok")
