from PIL import Image, ImageDraw
S=8; BASE=512
BLUE=(37,99,235); WHITE=(255,255,255); LIGHT=(191,219,254); BLACK=(17,24,39); GREY=(107,114,128)

LP=[(248.2,236.5),(113.0,197.5),(113.0,345.7),(248.2,382.1)]
RP=[(263.8,236.5),(399.0,197.5),(399.0,345.7),(263.8,382.1)]
DOT=(256.0,161.1,31.2)

def _draw(d, sc, ox, oy, c1, c2):
    def P(p): return ((ox+p[0]*sc)*S,(oy+p[1]*sc)*S)
    d.polygon([P(p) for p in LP], fill=c1)
    d.polygon([P(p) for p in RP], fill=c2)
    cx,cy,r=DOT
    d.ellipse([P((cx-r,cy-r)),P((cx+r,cy+r))], fill=c1)

def full_icon(size, bg=BLUE, c1=WHITE, c2=LIGHT, radius=112):
    n=size*S; sc=size/BASE
    im=Image.new('RGBA',(n,n),(0,0,0,0)); d=ImageDraw.Draw(im)
    d.rounded_rectangle([0,0,n-1,n-1], radius=radius*sc*S, fill=bg+(255,))
    _draw(d, sc, 0, 0, c1, c2)
    return im.resize((size,size), Image.LANCZOS)

def mark_only(size, c1=WHITE, c2=LIGHT, frac=0.72):
    """transparent mark, scaled into `frac` of the canvas, centered (adaptive safe zone)"""
    n=size*S; sc=size/BASE*frac; ox=(512-512*frac)/2; oy=(512-512*frac)/2
    im=Image.new('RGBA',(n,n),(0,0,0,0)); d=ImageDraw.Draw(im)
    _draw(d, sc, ox, oy, c1, c2)
    return im.resize((size,size), Image.LANCZOS)

for sz in (48,72,96,144,192,512): full_icon(sz).save(f'icon-{sz}.png')
full_icon(1024).save('icon-1024.png')
mark_only(432).save('adaptive-foreground-432.png')
mark_only(432,BLACK,GREY).save('adaptive-foreground-mono-432.png')
full_icon(512,WHITE,BLACK,GREY,radius=112).save('icon-mono-light-512.png')

# clean scale sheet
sizes=[48,72,96,144,192]; gap=48; pad=40
W=pad*2+sum(sizes)+gap*(len(sizes)-1); H=2*(192+pad*2)
sheet=Image.new('RGBA',(W,H),(255,255,255,255)); d=ImageDraw.Draw(sheet)
d.rectangle([0,H//2,W,H], fill=(17,24,39,255))
for row in (0,1):
    x=pad
    for sz in sizes:
        ic=full_icon(sz); y=row*(H//2)+pad+(192-sz)//2
        sheet.paste(ic,(x,y),ic); x+=sz+gap
sheet.save('scale-check.png')
print('done')
