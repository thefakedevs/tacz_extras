from pathlib import Path
import csv, hashlib, re, shutil

base=Path(__file__).resolve().parents[1]
src=base/'build'/'audit-final'
out=base.parents[1]/'outputs'/'audit-work'/'tacz'
out.mkdir(parents=True,exist_ok=True)
live=Path.home()/'AppData/Roaming/PrismLauncher/instances/1.21.1/minecraft'
def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def mods(path): return sorted(digest(p) for p in (path/'mods').glob('*.jar') if p.name!='extras-probe.jar')
assert mods(src)==mods(live)
report=(src/'test.out').read_text('utf-8',errors='replace').splitlines()
lines=[l for l in report if l.startswith(('ARSENAL ','EXTRAS '))]
(out/'audit.log').write_text('\n'.join(lines)+'\n','utf-8')
def table(name,header,rows):
    with (out/name).open('w',encoding='utf-8-sig',newline='') as f:
        csv.writer(f).writerows([header]+rows)
cases=[s.split() for s in lines if s.startswith('ARSENAL CASE ')]
matrix=[row[2:5]+[f.split('=',1)[1] for f in row[5:]] for row in cases]
table('guns.csv',['gun','mode','loadout','result','projectiles','aim','reload','script_error'],matrix)
kit=[s.split() for s in dict.fromkeys(lines) if s.startswith('ARSENAL KIT ')]
table('attachments.csv',['gun','attachment','allowed','installed'],[r[2:4]+[v.split('=')[1] for v in r[4:]] for r in kit])
for name in ['BASE','SHOP']:
    rows=[row for row in matrix if row[2]==name]
    print(name,len({r[0] for r in rows}),'guns',len(rows),'tests',sum(r[3]=='SUCCESS' for r in rows),'success')
    print('issues',*[r for r in rows if r[3]!='SUCCESS' or r[4]=='0' or r[5]!='true' or r[6] in ('0','BLOCKED') or r[7]=='true'][:12])
print('kits',len(kit),'attachments',*[r for r in kit if 'installed=false' in r])
for line in lines:
    if line.startswith(('ARSENAL INDEX','ARSENAL MATRIX','ARSENAL CLIENT_SHOOT','ARSENAL DONE','EXTRAS DONE','ARSENAL MISSING')): print(line[:150])
for p in src.glob('ta-*.png'):
    if p.stat().st_mtime>=(src/'game.pid').stat().st_mtime:
        shutil.copyfile(p,out/p.name)
sounds=sorted(set(re.findall(r"Missing tacz_sounds resource and fallback sound event, skipped\. sound=([^,]+),", "\n".join(report))))
(out/'missing-sounds.txt').write_text('\n'.join(sounds)+'\n','utf-8')
print('Missing action sounds',len(sounds))
assert any(l.startswith("ARSENAL DONE rendered=70 ") for l in lines)
assert any(l.startswith("EXTRAS DONE ") for l in lines)
assert len(matrix)==122 and all(r[3]=='SUCCESS' and int(r[4])>0 and r[5]=='true' and r[7]=='false' for r in matrix)
assert len(kit)==20 and all(r[4:]==['allowed=true','installed=true'] for r in kit)
assert not any(l.startswith(('ARSENAL MISSING','ARSENAL INSTALL_FAIL')) for l in lines)
assert len([l for l in lines if l.startswith('ARSENAL CLIENT_SHOOT ') and ' SUCCESS ' in l])==12
assert len([l for l in lines if l.startswith('ARSENAL PHOTO ') and int(l.split('=')[-1])>0])==12
assert all(int(r[6])>0 for r in matrix if r[2]=='SHOP')
natural=base/'build'/'audit-natural'
if (natural/'test.out').is_file():
    lines=[l for l in (natural/'test.out').read_text('utf-8',errors='replace').splitlines() if l.startswith(('ARSENAL ','EXTRAS '))]
    if any(l.startswith('EXTRAS DONE ') for l in lines):
        assert mods(natural)==mods(live)
        rechecks=[s for s in lines if s.startswith('ARSENAL NATURAL ')]
        assert len(rechecks)==3
        (out/'natural.log').write_text('\n'.join(rechecks)+'\n','utf-8')
        regular={}
        for line in rechecks:
            gun, mode, ticks, ammo=re.search(r'id=(.*?), mode=(.*?), shop=false\] ticks=(\d+) reload=(\d+) chamber=true scriptError=false',line).groups()
            regular[gun,mode]=int(ammo)+1
        merged=[r+[regular.get((r[0],r[1]),'') if r[2]=='BASE' else ''] for r in matrix]
        assert all(r[6]=='INVENTORY' or int(r[6])>0 or int(r[-1])>0 for r in merged)
        table('guns.csv',['gun','mode','loadout','result','projectiles','aim_requested','accelerated_reload','script_error','natural_reload_recheck'],merged)
        print(*[s for s in lines if s.startswith(('ARSENAL NATURAL','ARSENAL CLIENT_SHOOT'))],sep='\n')
        for p in natural.glob('ta-*.png'):
            if p.stat().st_mtime>=(natural/'game.pid').stat().st_mtime:
                shutil.copyfile(p,out/('natural-'+p.name))

