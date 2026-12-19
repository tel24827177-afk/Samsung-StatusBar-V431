"""Reject stale device art; compare exact PNG contents, not ZIP timestamps."""
import hashlib, json
from zipfile import ZipFile
with ZipFile("tools/original-icons.zip") as z:
    assert z.testzip() is None
    names=sorted(n for n in z.namelist() if n.endswith(".png"))
    assert len(names)==254 and len(set(names))==254
    h=hashlib.sha256()
    for n in names:
        h.update(n.encode()+b"\0"+hashlib.sha256(z.read(n)).digest())
    assert h.hexdigest()=="2faaf49df476357b9b6980465fc326246c020d221c82e97371fc7d05b347bebd", "Device export PNG contents differ; upload latest ZIP before building."
    d=json.loads(z.read("artwork_report.json"))
    assert hashlib.sha256(json.dumps(d,sort_keys=True,separators=(",",":")).encode()).hexdigest()=="7dcdb878d82a144ea31aee36b7e70691ef1b57690b42dba88b9565378ab3f04b", "Device report differs; upload latest ZIP."
print("Verified 254 exact device-exported PNGs and diagnostic report.")
