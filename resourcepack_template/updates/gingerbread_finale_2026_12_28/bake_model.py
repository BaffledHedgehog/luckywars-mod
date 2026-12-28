# Parametric domed loaf. Project the same centered cookie onto the cap
# and underside. Emit only the exposed parts of the vertical risers.
from pathlib import Path
import math,json
folder=Path(__file__).parent/'assets/skywars2'
N=32
def height(i,j):
 x,z=((a+.5)*2/N-1 for a in (i,j))
 q=x*x+z*z
 if q>=1:return None
 rim=(1-q)**.52
 return round(6.6-2.85*rim,2),round(7.5+5.9*rim,2)
def face(*uv):
 return dict(texture='#cake',uv=[round(x,3) for x in uv])
def cap(x,z):return 7.61+4.43*x,7.36+4.15*z
def model():
 for i in range(N):
  for j in range(N):
   bounds=height(i,j)
   if bounds is None:continue
   bottom,top=bounds
   x,z=i*2/N-1,j*2/N-1
   u,v=cap(x,z);s,t=cap(x+2/N,z+2/N)
   sides=dict(up=face(u,v,s,t),down=face(u,t,s,v))
   for name,di,dj in [('north',0,-1),('south',0,1),('east',1,0),('west',-1,0)]:
    adjacent=height(i+di,j+dj)
    if adjacent is not None and adjacent[1]>=top and adjacent[0]<=bottom:continue
    # Reproject along the face normal so a tall side samples its full
    # height. Vanilla north and east face U run opposite to south and west.
    if di:
     start=(z+2/N if di>0 else z)
     end=(z if di>0 else z+2/N)
    else:
     start=(x+2/N if dj<0 else x)
     end=(x if dj<0 else x+2/N)
    sides[name]=face(7.6+4.4*start,7.4-(top-8.4)*.85,
                     7.6+4.4*end,7.4-(bottom-8.4)*.85)
   yield dict(**{'from':[8+x*7.95,bottom,8+z*7.55],'to':[8+(x+2/N)*7.95,top,8+(z+2/N)*7.55]},
              shade=False,light_emission=8,faces=sides)
def write(name,obj):
 p=folder/name;p.parent.mkdir(parents=True,exist_ok=True)
 p.write_text(json.dumps(obj,separators=(',',':'))+'\n','utf8')
if __name__=='__main__':
 write('items/gingerbread_photo_mob.json',dict(model=dict(type='minecraft:model',model='skywars2:item/gingerbread_photo_mob')))
 write('models/item/gingerbread_photo_mob.json',dict(textures=dict(cake='skywars2:item/gingerbread_gallery',particle='#cake'),elements=list(model())))
