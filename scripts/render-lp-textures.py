"""Deterministic vinyl material assets; standard library only, never run during playback.
Groove/albedo and fixed incident-light maps are separate so the light never rotates.
"""
import math, struct, zlib
from pathlib import Path
SIZE=1080
OUT=Path(__file__).resolve().parents[1]/"syncmusic-client/src/main/resources/syncmusic/art"
OUT.mkdir(parents=True,exist_ok=True)
def png(name,rows):
    def chunk(kind,data):return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data)&0xffffffff)
    data=b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",SIZE,SIZE,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(b"".join(rows),9))+chunk(b"IEND",b"")
    (OUT/name).write_bytes(data)
def lobe(a,center,width):
    d=math.atan2(math.sin(a-center),math.cos(a-center));return math.exp(-d*d/width)
def byte(v):return max(0,min(255,int(v*255+.5)))
base=[];light=[]
for y in range(SIZE):
    br=bytearray([0]);lr=bytearray([0])
    for x in range(SIZE):
        u=(x+.5-SIZE/2)/(SIZE/2-2);v=(y+.5-SIZE/2)/(SIZE/2-2)
        r=math.hypot(u,v)
        if r>=1:br.extend((0,0,0,0));lr.extend((0,0,0,0));continue
        a=math.atan2(v,u)
        grain=((x*73856093 ^ y*19349663)&255)/255-.5
        groove=.5+.38*math.sin(r*720)+.08*math.sin(r*1360)+.04*math.sin(r*410)
        annulus=1 if .365<r<.975 else .15
        albedo=.031+.014*(1-r)+annulus*(.023*groove+.003*grain)
        edge=math.exp(-((r-.989)/.0027)**2)*(.04+.10*lobe(a,-2.25,.3))
        aa=min(1,(1-r)*SIZE/2)
        br.extend((byte(albedo+edge),byte(albedo*1.06+edge),byte(albedo*1.18+edge),byte(aa)))
        fall=min(1,max(0,(r-.355)/.1))*min(1,max(0,(1-r)/.035))
        radial=.56+.44*math.exp(-((r-.68)/.26)**2)
        bands=[(lobe(a,-2.28,.027),(.46,.80,.89),.88),
               (lobe(a,-2.0,.09),(.56,.70,.80),.24),
               (lobe(a,.80,.035),(.69,.49,.78),.60),
               (lobe(a,2.45,.055),(.59,.73,.82),.42),
               (lobe(a,-.68,.045),(.61,.49,.70),.31)]
        weights=[z[0]*z[2] for z in bands];w=sum(weights)
        rgb=[sum(weights[i]*bands[i][1][k] for i in range(len(bands)))/max(w,1e-9) for k in range(3)]
        alpha=min(.82,w*fall*radial*(.54+.46*groove))*aa
        lr.extend((byte(rgb[0]),byte(rgb[1]),byte(rgb[2]),byte(alpha)))
    base.append(bytes(br));light.append(bytes(lr))
png("vinyl-grooves.png",base);png("vinyl-light.png",light)
