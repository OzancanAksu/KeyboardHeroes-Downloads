# python3 assets.py : tiles and icons of the Store package, from icon-512.png.
import os
from PIL import Image,ImageDraw,ImageFilter
here=os.path.dirname(os.path.abspath(__file__));out=os.path.join(here,'..','Assets')
icon=Image.open(os.path.join(here,'icon-512.png')).convert('RGB')
shield=icon.crop((40,38,472,470))      # small sizes keep only the shield readable
def rounded(size,close):
 image=(shield if close else icon).resize((size,size),Image.LANCZOS)
 if size<=64:image=image.filter(ImageFilter.UnsharpMask(1,70,0))
 mask=Image.new('L',(size*4,size*4));ImageDraw.Draw(mask).rounded_rectangle((0,0,size*4-1,size*4-1),size*4*.18,fill=255)
 image=image.convert('RGBA');image.putalpha(mask.resize((size,size),Image.LANCZOS));return image
def save(image,name):image.save(os.path.join(out,name+'.png'))
for scale in (100,125,150,200):
 px=lambda n:round(n*scale/100)
 save(rounded(px(44),True),'Square44x44Logo.scale-%d'%scale)
 save(rounded(px(50),True),'StoreLogo.scale-%d'%scale)
 save(icon.resize((px(150),px(150)),Image.LANCZOS),'Square150x150Logo.scale-%d'%scale)
 w,h=px(310),px(150);wide=icon.resize((w,w),Image.LANCZOS).filter(ImageFilter.GaussianBlur(px(9))).crop((0,(w-h)//2,w,(w-h)//2+h))
 mark=rounded(px(126),False);wide.paste(mark,((w-mark.width)//2,(h-mark.height)//2),mark);save(wide,'Wide310x150Logo.scale-%d'%scale)
for size in (16,20,24,30,32,36,40,44,48,60,64,72,80,96,256):
 image=rounded(size,size<=64)
 for form in ('','_altform-unplated','_altform-lightunplated'):save(image,'Square44x44Logo.targetsize-%d%s'%(size,form))
sizes=[16,24,32,48,64,128,256]
frames=[rounded(s,s<=64) for s in sizes]
frames[-1].save(os.path.join(here,'KeyboardHeroes.ico'),append_images=frames[:-1],sizes=[(s,s) for s in sizes])
