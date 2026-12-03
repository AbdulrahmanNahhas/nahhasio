#!/usr/bin/env python3
"""Synthetic development fixtures only; never import a family catalog."""
from pathlib import Path
import hashlib, struct, zlib, sys
from math import cos, exp, sin
root=Path(sys.argv[1]).resolve()
(root/'artwork').mkdir(exist_ok=True)
def png(name,w,h,rows):
 def chunk(t,d):return struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
 data=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(b''.join(rows)))+chunk(b'IEND',b'')
 (root/'artwork'/name).write_bytes(data);return hashlib.sha256(data).hexdigest(),len(data)
def image(name,base):
 w,h=640,900; rows=[]
 for y in range(h):
  row=bytearray()
  for x in range(w):
   glow=max(0,1-((x-w*.6)**2+(y-h*.32)**2)**.5/430)
   orb=(x-w*.6)**2+(y-h*.32)**2<105**2
   ridge=y>h*.68+60*((x//80)%2)
   row.extend([min(255,int(c*(.3+.65*(1-y/h))+(100 if orb else 30)*glow)) if not ridge else int(c*.17) for c in base])
  rows.append(b'\0'+row)
 return png(name,w,h,rows)

def moon_landscape():
 """Deterministic original artwork for the visual review and its moving clip."""
 w,h=960,540
 rows=[]
 for y in range(h):
  row=bytearray(b'\0')
  v=y/h
  for x in range(w):
   u=x/w
   radius=((u-.34)*1.78)**2+(v-.41)**2
   glow=exp(-radius*15)
   grain=((x*43+y*97)^(x*y*17))%9-4
   sea=v>0.67+sin(u*7)*0.022+cos(u*39)*0.013
   if radius<.016:
    shade=(sin(u*130+sin(v*91)*.9)+cos(v*140+sin(u*61)))*7
    rgb=(222+shade,219+shade,196+shade)
   elif sea:
    reflection=exp(-abs(u-.34)*9)*(.45+.55*sin(v*900+cos(u*26)))
    rgb=(12+reflection*36,30+reflection*57,48+reflection*64)
   elif v>.60+sin(u*11)*.043+sin(u*36)*.023+sin(u*93)*.006:
    rgb=(18+glow*16,36+glow*26,55+glow*27)
   elif v>.58+sin(u*8+2)*.048+cos(u*31)*.026:
    rgb=(24+glow*22,48+glow*31,75+glow*26)
   else:
    star=65 if ((x*73856093)^(y*19349663))%1009==0 else 0
    rgb=(14+v*30+glow*40+star,20+v*50+glow*61+star,44+v*58+glow*74+star)
   row.extend(max(0,min(255,round(value+grain))) for value in rgb)
  rows.append(row)
 return png('moon-landscape.png',w,h,rows)
salt='00112233445566778899aabbccddeeff'
hash=salt+':'+hashlib.scrypt(b'demo12345',salt=salt.encode(),n=16384,r=16,p=1,dklen=64,maxmem=128*1024*1024).hex()
sql=['BEGIN;','SET TRANSACTION READ WRITE;']
def finish(name):
 sql.extend([f"UPDATE server_instance SET id='97900000-0000-4000-8000-000000000001', name='{name}';",'COMMIT;'])
 (root/'seed.sql').write_text('\n'.join(sql)+'\n')

for n,(email,role,kind,label) in enumerate([('admin@demo.local','owner','admin','المشرف التجريبي'),('friend@demo.local','member','family','حساب الصديق')],1):
 uid=f'demo-user-{n}'; aid=f'97000000-0000-4000-8000-{n:012}'
 sql += [f"INSERT INTO auth_users(id,name,email,role) VALUES('{uid}','{label}','{email}','{role}');",f"INSERT INTO accounts(id,auth_user_id,kind,status,display_name,avatar_key,slug) VALUES('{aid}','{uid}','{kind}','active','{label}','anon-{n}.png','demo-{n}');",f"INSERT INTO auth_accounts(id,account_id,provider_id,user_id,password) VALUES('{uid}','{uid}','credential','{uid}','{hash}');",f"INSERT INTO account_content_policies(account_id,audience,age,sexuality_risk,behavioral_risk,theology_risk) VALUES('{aid}','adult','18+','high','high','high');"]
if '--accounts-only' in sys.argv[2:]:
 finish('مكتبة التطوير المحلية')
 sys.exit()
for n,(name,ar,summary,color) in enumerate([('Moon Journey','رحلة القمر','قصة تجريبية عن رحلة بين النجوم، لاختبار تصفح المكتبة وصفحة العمل.',(90,140,240)),('Forest Letters','رسائل الغابة','عمل تجريبي عن أصدقاء يكتشفون غابة قديمة. بيانات وصور مولدة محليًا للعرض فقط.',(50,190,125)),('Amber City','مدينة الكهرمان','مغامرة تجريبية في مدينة مضيئة. يمكنك تعديلها بحرية في هذه المكتبة المعزولة.',(240,140,60))],1):
 tid=f'97100000-0000-4000-8000-{n:012}';iid=f'97200000-0000-4000-8000-{n:012}';asset=f'97300000-0000-4000-8000-{n:012}';filename=f'poster-{n}.png';sha,size=image(filename,color)
 sql += [f"INSERT INTO titles(id,canonical_title,sort_title,title_ar,summary,release_year) VALUES('{tid}','{name}','{name}','{ar}','{summary}',2024);",f"INSERT INTO installments(id,title_id,kind,position,title,summary,status,release_date) VALUES('{iid}','{tid}','season',1,'الموسم الأول','موسم تجريبي من ثلاث حلقات.','completed','2024-01-01');",f"INSERT INTO media_assets(id,path,sha256,mime_type,byte_size,width,height,original_filename) VALUES('{asset}','/media/uploads/{filename}','{sha}','image/png',{size},640,900,'{filename}');",f"INSERT INTO media_asset_assignments(asset_id,role,title_id,is_primary) VALUES('{asset}','poster','{tid}',true),('{asset}','banner','{tid}',true);"]
 for e in range(1,4):sql.append(f"INSERT INTO episodes(installment_id,number,position,title,release_date,runtime_minutes) VALUES('{iid}',{e},{e},'الحلقة التجريبية {e}','2024-01-0{e}',24);")
if '--visual-review' in sys.argv[2:]:
 sha,size=moon_landscape()
 title='97100000-0000-4000-8000-000000000001'
 asset='97300000-0000-4000-8000-000000000010'
 sql += [
  f"DELETE FROM media_asset_assignments WHERE title_id='{title}' AND role='banner';",
  f"INSERT INTO media_assets(id,path,sha256,mime_type,byte_size,width,height,original_filename) VALUES('{asset}','/media/uploads/moon-landscape.png','{sha}','image/png',{size},960,540,'moon-landscape.png');",
  f"INSERT INTO media_asset_assignments(asset_id,role,title_id,is_primary) VALUES('{asset}','banner','{title}',true);",
  "INSERT INTO installment_scores(installment_id,story,characters,depth,world_building,originality,craft) "
  "SELECT id,8.5,8,7.5,9,8,8.5 FROM installments WHERE title_id='97100000-0000-4000-8000-000000000001';",
  "INSERT INTO account_playback_states(account_id,installment_id,episode_id,is_played,played_manually,played_at) "
  "SELECT '97000000-0000-4000-8000-000000000001',e.installment_id,e.id,true,true,now() FROM episodes e "
  "WHERE e.installment_id='97200000-0000-4000-8000-000000000001' AND e.position=1;",
 ]
finish('مكتبة التطوير — بيانات تجريبية')
